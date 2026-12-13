//
// Copyright (c) 2009,2010 Michael Toth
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
package spiralcraft.task;

import java.io.PrintStream;
import java.net.URI;

import spiralcraft.app.PlaceContext;
import spiralcraft.cli.BeanArguments;
import spiralcraft.cli.CommandArguments;
import spiralcraft.command.Command;
import spiralcraft.common.ContextualException;
import spiralcraft.common.Lifecycle;
import spiralcraft.common.LifecycleException;
import spiralcraft.data.persist.AbstractXmlObject;

import spiralcraft.exec.Executable;
import spiralcraft.exec.ExecutionContext;
import spiralcraft.exec.ExecutionException;

import spiralcraft.lang.BindException;
import spiralcraft.lang.Context;
import spiralcraft.lang.Focus;
import spiralcraft.lang.SimpleFocus;
import spiralcraft.lang.util.LangUtil;
import spiralcraft.log.ClassLog;
import spiralcraft.log.Level;
import spiralcraft.service.ResourceContext;
import spiralcraft.service.Service;
import spiralcraft.util.ArrayUtil;
import spiralcraft.util.refpool.URIPool;
import spiralcraft.util.string.StringConverter;

/**
 * <p>An Executable that runs a task Scenario
 * </p>
 * 
 * @author mike
 *
 */
public class TaskRunner
  extends ResourceContext
  implements Executable
{

  private Scenario<?,?> scenario;
  private Scenario<?,?> chainLink;
  
  private Focus<?> rootFocus=new SimpleFocus<Void>();
  
  private final ClassLog log=ClassLog.getInstance(TaskRunner.class);
  private Level debugLevel=Level.INFO;
  
  private Thread executeThread;

  private Thread shutdownThread=new ShutdownHook();
  private URI serviceURI;
  private boolean printResult=false;
  private URI scenarioURI;
  private String[] scenarioArgs;
  private String[] contextArgs;
  private PlaceContext placeContext;
  private Lifecycle rootContext;
  
  
  {
    Runtime.getRuntime().addShutdownHook(shutdownThread);
  }
  
  /**
   * A Context in which the tasks will be run
   * 
   * @param context
   */
  public void setRootContext(Context context)
  { 
    if (context instanceof Lifecycle)
    { rootContext=(Lifecycle) context;
    }
    addContext(context);
  }
  
  /**
   * The PlaceContext in which the tasks will be run
   * 
   * @param placeContext
   */
  public void setPlaceContext(PlaceContext placeContext)
  { 
    this.placeContext=placeContext;
    addContext(placeContext);
  }

  
  /**
   * Log various messages during operation
   * 
   * @param debug
   */
  public void setDebugLevel(Level debugLevel)
  { this.debugLevel=debugLevel;
  }
  
  /**
   * A Service (or ServiceGroup) to activate before running the Scenario.
   * 
   * @param service
   */
  public void setService(Service service)
  { this.setServices(new Service[] {service});
  }
  
  /**
   * Specific the URI of the resource that defines the Service or ServiceGroup
   *   that provides a context for Scenario execution.
   * 
   * @param serviceURI
   */
  public void setServiceURI(URI serviceURI)
  { this.serviceURI=serviceURI;
  }
  
  @SuppressWarnings("rawtypes")
  public void setChain(Scenario<?,?>[] chain)
  { 
    scenario=Scenario.sequential(chain);
    if (chain.length==1)
    { chainLink=scenario;
    }
    else
    { chainLink=chain[chain.length-1];
    }  
  }
  
  /**
   * Provide a specific Focus chain into which the Scenario will be bound.
   * 
   * @param focus
   */
  public void setRootFocus(Focus<?> focus)
  { this.rootFocus=focus;
  }
  
  /**
   * Print the result to the ExecutionContext.out PrintWriter
   * 
   * @param printResult
   */
  public void setPrintResult(boolean printResult)
  { this.printResult=printResult;
  }
  
  
  public void loadScenario(URI uri)
    throws BindException
  { 
    Scenario<?,?> scenario=AbstractXmlObject.<Scenario<?,?>>create(uri,null).get();
    if (chainLink!=null)
    { 
      if (chainLink instanceof Chain<?,?>)
      { ((Chain<?,?>) chainLink).chain(scenario);
      }
      else
      { throw new BindException(chainLink+" cannot chain another scenario");
      }
    }
    chainLink=scenario;
    if (this.scenario==null)
    { this.scenario=chainLink;
    }
  }
    
  @Override
  public void execute(
    String... args)
    throws ExecutionException
  { 
    processArguments(args);    
    execute();
  }

  protected void processArguments(String[] args)
  {
    if (chainLink!=null)
    { configureScenario(args);
    }
    else
    { 
      new BeanArguments<TaskRunner>(this)
      {
        @Override
        public boolean processArgument(String arg)
        {
          scenarioURI=URIPool.create(arg);
          scenarioArgs=remainingArguments();
          return true;          
        }
        
      }.process(args);
    }
  }
  
  protected void configureScenario(String[] args)
  { 
    new BeanArguments<Scenario<?,?>>(chainLink)
    {
      @Override
      public boolean processArgument(String arg)
      {
        if (arg.equals("+"))
        { contextArgs=remainingArguments();
        }
        else if (arg.startsWith("+"))
        { contextArgs=ArrayUtil.prepend(remainingArguments(),arg);
        }
        else
        { 
          URI scenarioURI=URIPool.create(arg);
          try
          { 
            loadScenario(scenarioURI);
            configureScenario(remainingArguments());
          }
          catch (BindException x)
          { throw new RuntimeException("Error loading scenario "+scenarioURI,x);
          }

        }
        return true;
      }
      
    }.process(args);
    
  }
  
//  @Override
//  public Focus<?> bind(Focus<?> focus)
//    throws BindException
//  {
//    focus=super.bind(focus);
//    log.fine("TaskRunner binding scenario to "+focus.getSubject());
//    return scenario.bind(focus);
//  }  
  
  @Override
  public void bindComplete(Focus<?> focus)
    throws ContextualException
  { 
    Focus<?> serviceFocus=LangUtil.findFocus(Service.class,focus);
    push();
    try
    { 
      try
      { 
        if (scenarioURI!=null)
        {
          loadScenario(scenarioURI);
          if (scenarioArgs!=null)
          { configureScenario(scenarioArgs);
          }
        }
      }
      catch (BindException x)
      { 
        throw new ContextualException
          ("Error loading scenario "+scenarioURI,x);
      }
      
      if (serviceFocus!=null)
      { 
        if (logLevel.isDebug())
        { log.debug("Binding tasklet in service context "+focus.getFocusChain());
        }
        scenario.bind(serviceFocus);
      }
      else
      { 
        if (logLevel.isDebug())
        { log.debug("Binding tasklet in context "+focus.getFocusChain());
        }

        scenario.bind(focus);
      }
    }
    finally
    { pop();
    }
  }
  
  @SuppressWarnings({ "unchecked", "rawtypes" })
  protected void execute()
    throws ExecutionException
  {
    executeThread=Thread.currentThread();
      
  
    if (serviceURI!=null)
    { 
      try
      { 
        setService(AbstractXmlObject.<Service>instantiate(serviceURI).get());
      }
      catch (BindException x)
      { throw new ExecutionException("Error binding service "+serviceURI,x);
      }
    }
    
    try
    { bind(rootFocus);
    }
    catch (ContextualException x)
    { throw new ExecutionException("Error binding",x);
    }

  
    
    
            
    Throwable failure=null;
    push();
    try
    {
      if (rootContext!=null)
      { rootContext.start();
      }
      if (placeContext!=null)
      { placeContext.start();
      }
      start();

      if (scenario==null)
      { throw new ExecutionException("No scenario provided");
      }

      scenario.start();
      
      StringConverter converter
        =scenario.getResultReflector()!=null
        ?scenario.getResultReflector().getStringConverter()
        :null;
        
      try
      { 
        Command command=scenario.command();
        if (contextArgs!=null)
        { 
//          log.fine("Context is "+command.getContext());
          new CommandArguments
            (scenario.getContextReflector(),command)
              .process(contextArgs);
//          log.fine("Context is "+command.getContext());
        }
        command.execute();
        
        Object result=command.getResult();
        if (result!=null && printResult)
        {
          PrintStream out=ExecutionContext.getInstance().out();
          out.println
            (converter!=null
            ?converter.toString(result)
            :result.toString()
            );
        }
        
        if (result!=null && debugLevel.isDebug())
        { 
          log.log
            (Level.DEBUG,"Scenario "+scenario+" completed with result: "
            +result
            );
        }
        if (command.getException()!=null)
        {
          failure=command.getException();
          log.log
            (Level.SEVERE,"Scenario "+scenario+" complete with exception."
            ,failure
            );
        }
      }
      catch (Throwable x)
      { 
        failure=x;
        log.log(Level.SEVERE,"Uncaught exception running "+scenario,x);
      }
      scenario.stop();
      stop();
      if (placeContext!=null)
      { placeContext.stop();
      }
      if (rootContext!=null)
      { rootContext.stop();
      }
      if (failure!=null)
      { throw new ExecutionException("Scenario "+scenario+" failed",failure);
      }
    }   
    catch (LifecycleException x)
    { 
      throw new ExecutionException
        ("Error stopping scenario or service",x);
    }
    finally
    { pop();
    }
  }
 
  
  class ShutdownHook
    extends Thread
  { 
    @Override
    public void run()
    { 
      if (debugLevel.isDebug())
      { log.log(Level.DEBUG,"Interrupting for shutdown");
      }
      if (executeThread!=null && executeThread.isAlive())
      { executeThread.interrupt();
      }
    }
  }  
}
