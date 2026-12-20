//
// Copyright (c) 1998,2005 Michael Toth
// Spiralcraft Inc., All Rights Reserved
//
// This package is part of the Spiralcraft project and is licensed under
// a multiple-license framework.
//
// You may not use this file except in compliance with the terms found in the
// SPIRALCRAFT-LICENSE.txt file at the top of this distribution, or available
// at http://www.spiralcraft.org/licensing/SPIRALCRAFT-LICENSE.txt.
//
// Unless otherwise agreed to in writing, this software is distributed on an
// "AS IS" basis, WITHOUT WARRANTY OF ANY KIND, either express or implied.
//
package spiralcraft.pool;

import java.util.Stack;

import java.util.IdentityHashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.Iterator;
import java.util.List;
import java.util.Collection;

import spiralcraft.common.Lifecycle;
import spiralcraft.common.callable.Sink;
import spiralcraft.log.ClassLog;
import spiralcraft.log.Level;
import spiralcraft.meter.Meter;
import spiralcraft.meter.MeterContext;
import spiralcraft.meter.Register;
import spiralcraft.time.Clock;


public class Pool<T>
  implements Lifecycle
{

  private static final long STOP_WAIT_MS=10000;
  private static int NEXT_ID=0;
  protected String identifier;
  protected int id=NEXT_ID++;
  protected String tag;
  protected final ClassLog log=ClassLog.getInstance(getClass());
  protected Level logLevel
    =ClassLog.getInitialDebugLevel(getClass(),null);
  protected boolean fastCheckin;
  
  private int _overdueSeconds=600;
  private ResourceFactory<T> _factory;
  private int _idleSeconds=3600;
  private int _maxCapacity=Integer.MAX_VALUE;
  private int _initialSize=1;
  private int _minAvailable=1;
  private volatile long _lastUse=0;
  private long _maintenanceInterval=500;
  // A new keeper for each start: a keeper left running past the stop's
  //   bound keeps its own stopped state
  private Keeper _keeper;

  // Failures of the factory in a row, for the log; written by add(), on the
  //   keeper or at start
  private int _creationFailures;
  private Stack<Reference<T>> _available
    =new Stack<Reference<T>>();
  private IdentityHashMap<Object,Reference<T>> _out
    =new IdentityHashMap<>();
  private Object _monitor=new Object();
  private volatile boolean _started=false;
  // private Object _startLock=new Object();
  private boolean _conserve=false;
  private long _maxStartupMs;
  private long _maxCheckoutMs;
  
  private int _checkedInCount;
  private int _checkedOutCount;
  private int _checkInsCount;
  private int _checkOutsCount;
  private int _clientDiscardsCount;
  private int _waitsCount;
  private volatile int _waitingCount;
  private int _overdueDiscardsCount;
  private int _addsCount;
  private int _removesCount;
  private Sink<T> onCheckout;
  private Sink<T> onCheckin;
  private volatile boolean _stopping;

  private final LinkedList<T> returnQueue
    =new LinkedList<T>();

  private final HashSet<Ticket> waiters
    =new HashSet<Ticket>();
  
  private Meter meter;
  private Register checkedInRegister;
  private Register checkedOutRegister;
  private Register checkInsRegister;
  private Register checkOutsRegister;
  private Register clientDiscardsRegister;
  private Register waitsRegister;
  private Register waitingRegister;
  private Register overdueDiscardsRegister;
  private Register addsRegister;
  private Register removesRegister;

  /**
   * An identifier to associate with threads and resources to facilitate monitoring
   * 
   * @param id
   */
  public void setIdentifier(String id)
  { this.identifier=id;
  }
  
  /**
   * Conserve resources by not discarding them when demand drops,
   *   in order to promote maximum reuse.
   */
  public void setConserve(boolean val)
  { _conserve=val;
  }

  /**
   * 
   * @param ms The amount of time to wait when on checkout when
   *   no resources are available
   */
  public void setMaxCheckoutMs(long ms)
  { this._maxCheckoutMs=ms;
  }
  
  /**
   * 
   * @param ms The amount of time to allow the pool to restore
   *   to the initial state before returning from start
   */
  public void setMaxStartupMs(long ms)
  { this._maxStartupMs=ms;
  }
  
  /**
   * Specify the initial number of objects that
   *   will be created.
   */
  public void setInitialSize(int size)
  { 
    if (size<=0)
    { throw new IllegalArgumentException("Initial size of pool must be at least 1");
    }
    _initialSize=size;
  }

  /**
   * Specify the minimum number of available
   *   objects. When the number of available
   *   objects crosses below this threshold, new 
   *   objects will be added to the pool until
   *   this threshold is reached.
   */
  public void setMinAvailable(int size)
  { 
    if (size<=0)
    { throw new IllegalArgumentException("Minimum available objects in pool must be at least 1");
    }
    _minAvailable=size;
  }

  /**
   * Specify the maximum total of checked
   *   out and available items.
   */
  public void setMaxCapacity(int size)
  { _maxCapacity=size;
  }

  /**
   * Specify the time of no activity after which the pool
   *   will to the initial size.
   */
  public void setIdleTimeSeconds(int seconds)
  { _idleSeconds=seconds;
  }

  /**
   * Specify the component that creates and discards 
   *   pooled objects.
   */
  public void setResourceFactory(ResourceFactory<T> factory)
  { _factory=factory;
  }
  
  /**
   * Specify the maximum check-out time, after which
   *   an item will be discarded.
   */
  public void setOverdueTimeSeconds(int seconds)
  { _overdueSeconds=seconds;
  }

  public void setLogLevel(Level logLevel)
  { this.logLevel=logLevel;
  }
  
  /**
   * Offload the data structure updates when checking in to a separate thread.
   * 
   * @param fastCheckin
   */
  public void setFastCheckin(boolean fastCheckin)
  { this.fastCheckin=fastCheckin;
  }
  
  /**
   * Start the pool by filling it up to the minumum size and
   *   starting the Keeper.
   */
  @Override
  public void start()
  {
    tag="pool-"+(identifier!=null?(identifier+"-"):"")+id;
    synchronized (_monitor)
    {
      _stopping=false;
      _started=true;
      restoreInitial(_maxStartupMs);
      _keeper=new Keeper();
      _keeper.start();
      _monitor.notifyAll();
      
    }
    
  }

  /**
   * Wait for checked out resources to come back, for no longer than
   *   STOP_WAIT_MS. Called with the monitor held.
   */
  private void collectCheckouts()
  { 
    long deadline=System.currentTimeMillis()+STOP_WAIT_MS;
    try
    {
      while (!_out.isEmpty())
      { 
        long remaining=deadline-System.currentTimeMillis();
        if (remaining<=0)
        {
          log.info(tag+": Timed out waiting for "+_out.size()+" checkouts");
          break;
        }
        if (logLevel.isInfo())
        { 
          log.info(tag+": Waiting for "+_out.size()+" checkouts...");
          for (Object o : _out.keySet().toArray())
          { log.info(tag+": Checked out: "+o.toString());
          }
        }
        _monitor.wait(Math.min(5000,remaining));
      }
    }
    catch (InterruptedException x)
    {
      
    }
  }
  
  /**
   * Stop the pool and discard all resources
   */
  @Override
  public void stop()
  {
    if (logLevel.isFine())
    { log.fine("Stopping...");
    }
    Keeper keeper;
    synchronized (_monitor)
    {
      _stopping=true;
      _started=false;
      // Waiting checkouts fail as the pool stops, not at their timeout
      _monitor.notifyAll();
      collectCheckouts();
      keeper=_keeper;
    }

    // The keeper takes the monitor, so it is joined outside it; a pool
    //   never started has none
    if (keeper!=null)
    { keeper.stop();
    }

    synchronized (_monitor)
    {
      clearReturnQueue();
      while (!_available.isEmpty())
      { _factory.discardResource( popAvailable().resource );
      }
      if (!_out.isEmpty())
      {
        log.warning("Discarding "+_out.size()+" checked out entries");
        for (Reference<T> ref:_out.values())
        { 
          log.log(Level.WARNING,"Leaked allocation "+ref.resource.toString(),ref.checkOutStack);
          _factory.discardResource(ref.resource);
        }
        _out.clear();
      }
    }
    if (logLevel.isFine())
    { log.fine("Stopped.");
    }
  }

  public int getTotalSize()
  { return _available.size()+_out.size();
  }

  public int getNumAvailable()
  { return _available.size();
  }
  /**
   * Whether the pool is started, for a subclass's hooks: a check-in to a
   *   stopped pool is discarded after its hook runs.
   */
  protected boolean isStarted()
  { return _started;
  }


  public void setOnCheckout(Sink<T> onCheckout)
  { this.onCheckout=onCheckout;
  }

  public void setOnCheckin(Sink<T> onCheckin)
  { this.onCheckin=onCheckin;
  }
  
  public void installMeter(MeterContext meterContext)
  { 
    meter=meterContext.meter("pool");
    checkedInRegister=meter.register("checkedIn");
    checkedOutRegister=meter.register("checkedOut");
    checkInsRegister=meter.register("checkIns");
    checkOutsRegister=meter.register("checkOuts");
    clientDiscardsRegister=meter.register("clientDiscards");
    waitsRegister=meter.register("waits");
    waitingRegister=meter.register("waiting");
    overdueDiscardsRegister=meter.register("overdueDiscards");
    addsRegister=meter.register("adds");
    removesRegister=meter.register("removes");
  }
  
  /**
   * Checkout an object from the pool of
   *   available object.
   */
  public T checkout()
    throws InterruptedException
  {
    long lastUse=Clock.instance().approxTimeMillis();
    T ret=null;

    // When none is available, take back one of the resources returned (fast
    //   check-in) before waiting, outside the monitor, so a sequential
    //   checkout reuses what was just returned instead of waiting for the
    //   keeper and a new resource. A checkout that finds one available is
    //   not delayed, and the keeper takes back the rest.
    boolean noneAvailable;
    synchronized (_monitor)
    { noneAvailable=_available.isEmpty();
    }
    if (noneAvailable)
    { checkinOneReturned();
    }

    synchronized (_monitor)
    {
      if (_stopping)
      { throw new InterruptedException("Pool is stopping");
      }
      _lastUse=lastUse;
      if (!_started)
      { 
        if (logLevel.isDebug())
        { log.debug("Waiting for pool to start");
        }
        waitOnMonitor();
        if (logLevel.isDebug())
        { log.debug("Notified that pool started");
        }
      }

      while (_available.isEmpty() && _started)
      { 
        _keeper.wake();
        if (_available.isEmpty())
        {
          Ticket ticket=null;
          try
          { 
            _waitsCount++;
            _waitingCount++;
            if (meter!=null)
            { 
              waitsRegister.inc();
              waitingRegister.inc();
            }

            ticket=new Ticket();
            waiters.add(ticket);
            waitOnMonitor();
            waiters.remove(ticket);
            long waitTime=System.currentTimeMillis()-ticket.timestamp;
            if (waitTime>10)
            { log.info("Waited "+waitTime+" ms for pool "+tag);
            }
          }
          catch (InterruptedException x)
          { 
            waiters.remove(ticket);
            throw x;
          }
          finally
          { 
            _waitingCount--;
            if (meter!=null)
            { waitingRegister.dec();
            }
          }
        }
      }
      
      if (_started)
      {
        Reference<T> ref=popAvailable();
        ref.checkOutTime=Clock.instance().approxTimeMillis();
        ref.checkOutStack=new Exception();
        putOut(ref);
        _checkOutsCount++;
        if (meter!=null)
        { checkOutsRegister.inc();
        }

        if (logLevel.isFine())
        { log.fine("Checkout from "+tag+" complete");
        }
        ret=ref.resource;
      }
      else
      { throw new InterruptedException("Pool is stopping");
      }

    }
    
    if (onCheckout!=null)
    { 
      try
      { onCheckout.accept(ret);
      }
      catch (Exception x)
      { log.log(Level.WARNING,"Error running onCheckout",x);
      }
    }
    return ret;
  }

  private void waitOnMonitor()
    throws InterruptedException
  {
    if (_maxCheckoutMs>0)
    {
      long start=System.currentTimeMillis();
      _monitor.wait(_maxCheckoutMs);
      if (System.currentTimeMillis()-start>=_maxCheckoutMs)
      { 
        throw new InterruptedException
          ("Checkout timed out after "+_maxCheckoutMs+"ms");
      }
    }
    else
    { _monitor.wait();
    }
    
  }
  
  public void checkin(T resource)
  { 
    if (fastCheckin)
    { 
      synchronized(returnQueue)
      { returnQueue.add(resource);
      }
    }
    else
    { doCheckin(resource);
    }
  }
  
  /**
   * Return a checked out object to the pool
   *   of available objects.
   */
  private void doCheckin(T resource)
  {
    
    if (onCheckin!=null)
    { 
      try
      { onCheckin.accept(resource);
      }
      catch (Exception x)
      { log.log(Level.WARNING,"Error running onCheckin",x);
      }
    }
    
    _lastUse=Clock.instance().approxTimeMillis();

    synchronized (_monitor)
    {
      // Counted under the monitor: check-ins run on the keeper and on
      //   checking-out threads at once
      _checkInsCount++;
      if (meter!=null)
      { checkInsRegister.inc();
      }

      Reference<T> ref=removeOut(resource);
      if (ref!=null)
      {
        ref.checkOutStack=null;
        if (_started)
        { pushAvailable(ref);
        }
        else
        { _factory.discardResource(resource);
        }
        _monitor.notify();
      }
      else
      { log.log(Level.WARNING,"Unbalanced checkin to "+tag+": "+resource.toString()); 
      }
    }

    
  }


  /**
   * Discard a checked out object. A new object will be created to
   *   fill the void if required. Used when it is known that an
   *   object is corrupt or has expired for some reason.
   */
  public void discard(T resource)
  {
    _lastUse=Clock.instance().approxTimeMillis();
    synchronized (_monitor)
    {
      removeOut(resource);
      _clientDiscardsCount++;
      if (meter!=null)
      { clientDiscardsRegister.inc();
      }
    }

    _factory.discardResource(resource);
  }

  //////////////////////////////////////////////////////////////////
  //
  // Private Members
  //
  //////////////////////////////////////////////////////////////////

  private void checkinOneReturned()
  {
    if (fastCheckin)
    {
      T resource;
      synchronized (returnQueue)
      {
        if (returnQueue.isEmpty())
        { return;
        }
        resource=returnQueue.removeFirst();
      }
      doCheckin(resource);
    }
  }

  private void clearReturnQueue()
  {
    if (fastCheckin)
    {
      while (true)
      {
        T resource;
        synchronized (returnQueue)
        {
          if (returnQueue.isEmpty())
          { break;
          }
        
          resource=returnQueue.removeFirst();
          
        }
        doCheckin(resource);
      }
    }
  }
  
  class Keeper
    implements Runnable
  {
    private volatile boolean _done=false;
    private int _numTimes=0;
    private Object _keeperMonitor=new Object();
    private String name;
    private volatile boolean _requested=false;
    private Thread keeperThread;

    public void stop()
    { 
      if (logLevel.isFine())
      { log.fine("Keeper stopping...");
      }
    
      _done=true;
      synchronized (_keeperMonitor)
      { _keeperMonitor.notify();
      }
      try
      {
        keeperThread.join(STOP_WAIT_MS);
        if (keeperThread.isAlive())
        {
          log.warning
            (name+": Did not stop within "+STOP_WAIT_MS+"ms; the pool stops"
            +" without it"
            );
        }
      }
      catch (InterruptedException x)
      { log.fine("Interrupted joining keeper thread",x);
      }
      if (logLevel.isFine())
      { log.fine("Keeper stopped...");
      }
    }

    
    public void work()
    {
      clearReturnQueue();
      if (_factory!=null)
      {
        _numTimes++;
        try
        {
          if (_overdueSeconds>0)
          { discardOverdue();
          }
  
          if ( System.currentTimeMillis()-_lastUse>(_idleSeconds*1000) )
          {
            if ( getTotalSize()>_initialSize)
            { restoreInitial(0);
            }
          }
          else
          { grow();
          }
        }
        catch (Exception x)
        { log.warning(name+": "+x.toString());
        }
      }
      else
      { log.log(Level.SEVERE,"No factory installed");
      }
      
    }

    @Override
    public void run()
    {
      
      while (!_done)
      {
        
        // Keep work outside the scope of the lock
        work();
        
        while (_requested && !_done)
        { 
          // A request went unsatisfied while we were doing work
          //   make sure we stay ahead of the queue
          synchronized(_keeperMonitor)
          { _requested=false;
          }
          work();
        }
        
        if (_done)
        { break;
        }
        
        synchronized(_keeperMonitor)
        {
          try
          {
            if (!_done)
            { _keeperMonitor.wait(_maintenanceInterval);
            }
          }
          catch (InterruptedException x)
          { 
            log.log(Level.WARNING,"Pool keeper interrupted",x);
            
          }
          _requested=false;
        }        
        
      }
    }
    
    public void start()
    { 
      synchronized (_keeperMonitor)
      { 
        this.name="PoolKeeper-"+(identifier!=null?(identifier+"-"):"")+id;      
        keeperThread=new Thread(this,name);
        keeperThread.setDaemon(true);
        keeperThread.setPriority(keeperThread.getPriority()+1);
        keeperThread.start();
      }
    }
    
    public void wake()
    { 
      synchronized (_keeperMonitor)
      { 
        _requested=true;
        _keeperMonitor.notify();
      }
    }
  }



  private void putOut(Reference<T> ref)
  { 
    _out.put(ref.resource,ref);
    _checkedOutCount++;
    if (meter!=null)
    { checkedOutRegister.inc();
    }

  }

  private Reference<T> removeOut(Object res)
  { 
    Reference<T> ref=_out.remove(res);
    if (ref!=null)
    { 
      _checkedOutCount--;
      if (meter!=null)
      { checkedOutRegister.dec();
      }

    }
    return ref;
  }

  private void restoreInitial(long maxWait)
  {
    long start=System.currentTimeMillis();
    
    while (getTotalSize()<_initialSize
           && _started
           && (maxWait==0
               || System.currentTimeMillis()-start<maxWait
               )
          )
    {
      // A failure waits for the keeper's next cycle
      if (!add())
      { break;
      }
    }
    
    if (!_conserve)
    {
      while (getTotalSize()>_initialSize && getNumAvailable()>0)
      { remove();
      }
    }
  }

  private int returnQueueSize()
  {
    synchronized (returnQueue)
    { return returnQueue.size();
    }
  }

  private void grow()
  {
    // Include _waitingCount in computation to stay ahead of rush
    while ( ( getNumAvailable() + returnQueueSize() - _waitingCount)
              <_minAvailable
            && getTotalSize()<_maxCapacity 
            && _started
          )
    {
      // A failure waits for the keeper's next cycle
      if (!add())
      { break;
      }
    }
  }

  @SuppressWarnings("unchecked")
  private void discardOverdue()
  {

    
    Reference<T>[] snapshot;
    synchronized (_monitor)
    { 
      Collection<Reference<T>> collection=_out.values();
      snapshot=(Reference<T>[]) new Reference<?>[collection.size()];
      collection.toArray(snapshot);
    }

    List<T> discardList=null;
    long time=Clock.instance().approxTimeMillis();

    for (int i=0;i<snapshot.length;i++)
    {
      if (time-snapshot[i].checkOutTime>_overdueSeconds*1000)
      {
        Reference<T> ref=null;
        synchronized (_monitor)
        {
          // Tested again under the monitor: the resource may have been
          //   returned and checked out again since the snapshot
          Reference<T> current=_out.get(snapshot[i].resource);
          if (current!=null
              && time-current.checkOutTime>_overdueSeconds*1000
             )
          { ref=removeOut(snapshot[i].resource);
          }
          if (ref!=null)
          {
            _overdueDiscardsCount++;
            if (meter!=null)
            { overdueDiscardsRegister.inc();
            }
          }
        }
        if (ref!=null)
        { 
          if (discardList==null)
          { discardList=new LinkedList<T>();
          }
          discardList.add(ref.resource);
        }
      }
    }

    if (discardList!=null)
    {
      Iterator<T> it=discardList.iterator();
      while (it.hasNext())
      { _factory.discardResource(it.next());
      }
    }
    
  }

  /**
   * Create a resource and add it to the pool
   *
   * @return false when the factory failed to create one
   */
  private boolean add()
  {
    Reference<T> ref=new Reference<T>();
    try
    { ref.resource=_factory.createResource();
    }
    catch (Throwable x)
    {
      // The first failure of a streak in full, the rest briefly
      _creationFailures++;
      if (_creationFailures==1)
      { log.log(Level.SEVERE,"Exception creating pooled resource. ",x);
      }
      else if (logLevel.isFine())
      {
        log.fine
          ("Exception creating pooled resource ("+_creationFailures
          +" in a row): "+x
          );
      }
    }

    if (ref.resource!=null)
    {
      if (_creationFailures>0)
      {
        log.info
          ("Created a pooled resource after "+_creationFailures
          +" failures"
          );
        _creationFailures=0;
      }

      boolean stopped;
      synchronized (_monitor)
      { 
        // Every resource created is counted, as before the keeper's join
        //   was bounded; one created after a stop is discarded, the stop's
        //   sweep having passed
        _addsCount++;
        if (meter!=null)
        { addsRegister.inc();
        }
        stopped=!_started;
        if (!stopped)
        {
          pushAvailable(ref);
          _monitor.notify();
        }
      }
      if (stopped)
      {
        if (logLevel.isFine())
        { log.fine(tag+": Discarding a resource created after the stop");
        }
        _factory.discardResource(ref.resource);
        return true;
      }

      if (logLevel.isDebug())
      { log.fine("Added resource "+ref.resource.getClass().getName());
      }
      return true;
    }
    return false;
  }

  private Reference<T> popAvailable()
  {
    Reference<T> ret=_available.pop();
    _checkedInCount--;
    if (meter!=null)
    { checkedInRegister.dec();
    }
    return ret;
  }

  private void pushAvailable(Reference<T> ref)
  {
    _available.push(ref);
    _checkedInCount++;
    if (meter!=null)
    { checkedInRegister.inc();
    }
  }

  private void remove()
  {
    T resource=null;

    synchronized (_monitor)
    {
      if (!_available.isEmpty())
      {
        resource=popAvailable().resource;
        _removesCount++;
        if (meter!=null)
        { removesRegister.inc();
        }
      }
    }
    
    if (resource!=null)
    {
      try
      { _factory.discardResource(resource);
      }
      catch (Exception x)
      { log.log(Level.WARNING,"Exception discarding pooled resource. ",x);
      }
    }
  }
}



class Reference<X>
{
  public X resource;
  public long checkOutTime;
  public volatile Throwable checkOutStack;
}

class Ticket
{
  public final Thread thread=Thread.currentThread();
  public final long timestamp=System.currentTimeMillis();
}