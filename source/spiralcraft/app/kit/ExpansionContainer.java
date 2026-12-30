//
// Copyright (c) 2010 Michael Toth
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
package spiralcraft.app.kit;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;

import spiralcraft.app.CallContext;
import spiralcraft.app.Component;
import spiralcraft.app.Dispatcher;
import spiralcraft.app.DisposeMessage;
import spiralcraft.app.InitializeMessage;
import spiralcraft.app.Message;
import spiralcraft.app.Parent;
import spiralcraft.app.State;
import spiralcraft.common.ContextualException;
import spiralcraft.lang.BindException;
import spiralcraft.lang.Binding;
import spiralcraft.lang.Channel;
import spiralcraft.lang.Focus;
import spiralcraft.lang.IterationDecorator;
import spiralcraft.lang.reflect.BeanReflector;
import spiralcraft.lang.spi.ThreadLocalChannel;
import spiralcraft.log.Level;
import spiralcraft.util.LookaroundIterator;

public class ExpansionContainer<C,T>
  extends StandardContainer
{ 
  
  private Focus<T> looknowFocus;
  protected Focus<T> lookaheadFocus;
  protected Focus<T> lookbehindFocus;
  protected Focus<T> stateValueFocus;

  private IterationDecorator<C,T> decorator;
  private ThreadLocalChannel<T> valueChannel;
  private ThreadLocalChannel<T> lookaheadChannel;
  private ThreadLocalChannel<T> lookbehindChannel;
  private Binding<String> idX;
  private Binding<String> selector;
//  private UnaryFunctionBinding<T,Boolean,RuntimeException> changedX;
  
  private ThreadLocalChannel<Iteration> iterationLocal
    =new ThreadLocalChannel<Iteration>
      (BeanReflector.<Iteration>getInstance(Iteration.class));

  private ThreadLocalChannel<C> collectionLocal;

  private boolean initializeContent;


  public ExpansionContainer(Parent parent)
  { super(parent);
  }
  
  public ExpansionContainer(Parent parent,Component[] children)
  { super(parent,children);
  }
  
  /**
   * Gives the id of the item a call is for, when its path has SELECTED here
   */
  public void setSelector(Binding<String> selector)
  { this.selector=selector;
  }

  public void setIdX(Binding<String> idX)
  { this.idX=idX;
  }
  
//  public void setChangedX(UnaryFunctionBinding<T,Boolean,RuntimeException> changedX)
//  { this.changedX=changedX;
//  }
  
  /**
   * 
   * @return The current index of the iteration being performed by the 
   *   current Thread
   */
  public int getIndex()
  { return iterationLocal.get().index;
  }
  
  /**
   * 
   * @return Whether the iteration being performed by the 
   *   current Thread is on the last element
   */
  public boolean isLast()
  { return !iterationLocal.get().hasNext;
  }
  
  /**
   * 
   * @return Whether the iteration being performed by the 
   *   current Thread is on the last element
   */
  public boolean isFirst()
  { return iterationLocal.get().index==0;
  }

  
//  public Focus<?> getLookaheadFocus()
//  { return lookaheadFocus;
//  }
//  
//  public Focus<?> getLookbehindFocus()
//  { return lookbehindFocus;
//  }

  /**
   * <p>Indicate whether the Initialize message should run the iteration and
   *   propogate the message to any content created as a result.
   * </p>
   * 
   * <p>The default value is false, to avoid the unnecessary retrieval of
   *   potentially expensive data.
   * </p>
   *   
   * @param val
   */
  public void setInitializeContent(boolean val)
  { initializeContent=val;
  }
  
  
  @SuppressWarnings("unchecked")
  @Override
  public void relayMessage
    (final Dispatcher dispatcher
    ,Message message
    )
  {
    if (logLevel.isFine())
    { log.log(Level.FINE,"Relay message..."+message);
    }
    ExpansionState<C,T> state=(ExpansionState<C,T>) dispatcher.getState();

    Integer index=dispatcher.getNextRoute();
    if (state==null || !state.isValid())
    { 
      if (message.getType()!=InitializeMessage.TYPE
          || initializeContent
          )
      { messageRefresh(dispatcher,message,index,state);
      }
    }
    else
    { messageRetraverse(dispatcher,message,index,state);
    }
  }
  
  /**
   * <p>Message the component tree using the source iteration, creating or
   *   refreshing child states where necessary
   * </p>
   * 
   * @param dispatcher
   * @param message
   * @param path
   * @param state
   */
  private void messageRefresh
    (Dispatcher dispatcher
   ,Message message
   ,Integer path
   ,ExpansionState<C,T> state
   )
  { 
    synchronized (state)
    {
      // Before anything is in place for the thread, as this can fail
      String segment=itemSegment(message);
      collectionLocal.push();
      
      LinkedList<T> newData=new LinkedList<T>();
      HashSet<String> preserve=new HashSet<String>();
      Iterator<T> it=decorator.iterator();
      valueChannel.push();
      try
      {
        while (it.hasNext())
        {
          T item=it.next();
          if (logLevel.isFine())
          { log.log(Level.FINE,"Pre-refresh "+item);
          }
          newData.add(item);
          if (idX!=null)
          {
            valueChannel.set(item);
            String id=idX.get();
            ExpansionState<C,T>.MementoState existingChild=state.findChild(id);
          
            if (existingChild!=null )
            { 
              if (item.equals(existingChild.getValue()))
              { 
                // TODO: Make comparison pluggable
                preserve.add(id);
              }
            }
          }
        }
        
        for (ExpansionState<C,T>.MementoState existingChild:state.getChildren())
        { 
          if (!preserve.contains(existingChild.getLocalId()))
          {
            if (logLevel.isFine())
            { 
              log.log(Level.FINE,"Unmapping "+existingChild
                +" ("+existingChild.getLocalId()+")");
            }
            if (initializeContent)
            { 
              valueChannel.set(existingChild.getValue());
              dispatchToItem(dispatcher,DisposeMessage.INSTANCE,existingChild);
            }
            
            state.unmapChild(existingChild);
            
          }
        }
      }
      finally
      { valueChannel.pop();
      }
      
      state.startRefresh(collectionLocal.get());
      
      
      
      Iteration iter=new Iteration(segment,newData.size());
      iterationLocal.push(iter);
      try
      {
        if (logLevel.isDebug())
        { log.log(Level.DEBUG,"refreshing...");
        }      
      
        LookaroundIterator<T> cursor 
          = new LookaroundIterator<T>(newData.iterator());

        while (cursor.hasNext())
        { messageRefreshChild(dispatcher,message,cursor,iter,path,state);
        }
        state.trim(iter.index);
        state.setValid(true);
        checkFound(iter);

        if (logLevel.isDebug())
        { log.log(Level.DEBUG,"refreshed "+iter.index+" elements");
        }
        
        

      }
      finally
      { 
        iterationLocal.pop();
        collectionLocal.pop();
      }
    }
    
  }

  
  private void messageRefreshChild
    (Dispatcher dispatcher
    ,Message message
    ,LookaroundIterator<T> cursor
    ,Iteration iter
    ,Integer path
    ,ExpansionState<C,T> state
    )
  {
    T lastVal=cursor.getPrevious();
      
    T childVal=cursor.next();
    iter.hasNext=cursor.hasNext();
    
    pushElement(lastVal,childVal,cursor.getCurrent());
    try
    {
      if (logLevel.isFine())
      { log.log(Level.FINE,"Refreshing "+childVal);
      }
      String id=(idX!=null?idX.get():"$"+iter.index);
      if (state!=null)
      { 
        ExpansionState<C,T>.MementoState childState=state.findChild(id);

        if (childState==null)
        { 
          childState=state.createChild(iter.index,childVal,id);
          if (initializeContent && message.getType()!=InitializeMessage.TYPE)
          { dispatchToItem(dispatcher,InitializeMessage.INSTANCE,childState);
          }
        }
        else
        { state.moveChild(iter.index,childState);
        }
      }
      
      
      if (isRouted(message,path,iter,id))
      { routeItem(dispatcher,message,iter);
      }
    }
    finally
    { popElement();
    }
    iter.index++;
  }
  
  /**
   * <p>Retraverse the last iteration as represented in the ExpansionState
   * </p>
   * 
   * @param dispatcher
   * @param message
   * @param path
   */
  private void messageRetraverse
    (Dispatcher dispatcher
    ,Message message
    ,Integer path
    ,ExpansionState<C,T> state
    )
  { 
    // Before anything is in place for the thread, as this can fail
    String segment=itemSegment(message);
    collectionLocal.push(state.getCollection());
    Iteration iter=new Iteration(segment,state.getChildren().size());
    iterationLocal.push(iter);
    try
    {
      if (logLevel.isDebug())
      { log.log(Level.DEBUG,"retraversing...");
      }      
        
      LookaroundIterator<ExpansionState<C,T>.MementoState> cursor 
        = new LookaroundIterator<ExpansionState<C,T>.MementoState>
          (state.iterator());

      while (cursor.hasNext())
      { messageRetraverseChild(dispatcher,message,cursor,iter,path);
      }
      checkFound(iter);
      
      if (logLevel.isDebug())
      { log.log(Level.DEBUG,"retraversed "+iter.index+" elements");
      }
    }
    finally
    { 
      iterationLocal.pop();
      collectionLocal.pop();
    }
  }
  
  /**
   * Whether an item is on the message's way: the item its path names, or,
   *   when the path ends at this component, every item if the message is
   *   multicast or a child subscribes to its type
   */
  private boolean isRouted
    (Message message,Integer path,Iteration iter,String id)
  {
    if (path!=null)
    { return path==iter.index;
    }
    if (iter.segment!=null)
    {
      return iter.segment.equals(ALL)
        || (iter.position!=null
            ?iter.position==iter.index
            :iter.segment.equals(id)
           );
    }
    return message.isMulticast()
      || (subscribedTypes!=null
          && subscribedTypes.contains(message.getType())
         );
  }

  private void messageRetraverseChild
    (Dispatcher dispatcher
    ,Message message
    ,LookaroundIterator<ExpansionState<C,T>.MementoState> cursor
    ,Iteration iter
    ,Integer path
    )
  {
    T lastVal
      =cursor.getPrevious()!=null
      ?cursor.getPrevious().getValue()
      :null;
      
    ValueState<T> childState=cursor.next();
    iter.hasNext=cursor.hasNext();
    if (isRouted(message,path,iter,childState.getLocalId()))
    {
      pushElement
        (lastVal
        ,childState.getValue()
        ,cursor.getCurrent()!=null
          ?cursor.getCurrent().getValue()
          :null
        );
      
      try
      { routeItem(dispatcher,message,iter);
      }
      finally
      { popElement();
      }
    }
    iter.index++;    
  }
  
  /**
   * Take the item's segment, then relay to its children as any container
   */
  private void routeItem
    (Dispatcher dispatcher,Message message,Iteration iter)
  {
    boolean call=iter.segment!=null;
    iter.found=true;
    dispatcher.descend(iter.index,message.isOutOfBand());
    if (call)
    { callContext.descend();
    }
    try
    { super.relayMessage(dispatcher,message);
    }
    finally
    { 
      if (call)
      { callContext.ascend();
      }
      dispatcher.ascend(message.isOutOfBand());
    }
  }

  /**
   * Send a message about the item itself to its children, apart from the
   *   path of the message being relayed
   */
  private void dispatchToItem
    (Dispatcher dispatcher
    ,Message message
    ,ExpansionState<C,T>.MementoState item
    )
  {
    for (int i=0;i<children.length;i++)
    {
      State childState=item.getChild(i);
      if (childState==null)
      {
        childState=children[i].createState();
        item.setChild(i,childState);
      }
      dispatcher.dispatch(message,children[i],childState,null);
    }
  }

  /**
   * The segment for an item, read from the selector when the path leaves it
   *   to this component
   */
  private String itemSegment(Message message)
  {
    String segment=callSegment(message);
    if (!CallContext.SELECTED.equals(segment))
    { return segment;
    }
    if (selector==null)
    { throw new IllegalStateException("There is no selector for an item");
    }
    String id=selector.get();
    if (id==null || id.equals(ALL))
    {
      throw new IllegalStateException
        ("No one item is selected: "+selector.getText()+" is "+id);
    }
    return id;
  }

  private void checkFound(Iteration iter)
  {
    if (iter.segment!=null && !iter.found && !iter.segment.equals(ALL))
    { throw segmentNotFound(iter.segment,iter.count);
    }
  }

  private void pushElement(T lastVal,T val,T nextVal)
  {
    lookbehindChannel.push(lastVal);
    valueChannel.push(val);
    lookaheadChannel.push(nextVal);  
  }
  
  private void popElement()
  {
    lookaheadChannel.pop();
    valueChannel.pop();
    lookbehindChannel.pop();
  }
    
  
  


  @SuppressWarnings({ "unchecked", "rawtypes" })
  @Override
  public void bind(Focus<?> parentFocus)
    throws ContextualException
  {
    Channel<?> target=parentFocus.getSubject();
    if (target==null)
    { throw new BindException("Focus "+parentFocus+" has no subject");
    }
    
    collectionLocal=new ThreadLocalChannel(target,true);
  
    decorator=
      collectionLocal.<IterationDecorator>decorate(IterationDecorator.class);
    
    if (decorator==null)
    { 
      throw new BindException
        ("Cannot iterate through a "
          +target.getContentType().getName()
          +" ("+target.getReflector().getTypeURI()+")"
        );
    }
    
    {
      valueChannel
        =new ThreadLocalChannel<T>(decorator.getComponentReflector());
    
      if (selector!=null)
      { selector.bind(parentFocus);
      }
      looknowFocus=parentFocus.chain(valueChannel);
      if (idX!=null)
      { idX.bind(looknowFocus);
      }

    }
    
    {
      lookaheadChannel
        =new ThreadLocalChannel<T>(decorator.getComponentReflector());

      lookaheadFocus=parentFocus.chain(lookaheadChannel);

      
    }
    
    {
      lookbehindChannel
        =new ThreadLocalChannel<T>(decorator.getComponentReflector());
      lookbehindFocus=parentFocus.chain(lookbehindChannel);
      
      
    }
    
    if (logLevel.isDebug())
    { log.log(Level.DEBUG,"Iterator exposes "+valueChannel);
    }
    super.bind(looknowFocus);
  }
    
  class Iteration
  {
    public int index;
    public boolean hasNext;
    public final String segment;
    public final Integer position;
    public final int count;
    public boolean found;

    Iteration(String segment,int count)
    {
      this.segment=segment;
      this.count=count;
      this.position=segment!=null?position(segment,count):null;
    }
    
  }
  
  
  
}
