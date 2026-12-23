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



import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import spiralcraft.app.CallContext;
import spiralcraft.app.CallMessage;
import spiralcraft.app.Component;
import spiralcraft.app.Container;
import spiralcraft.app.DispatchFilter;
import spiralcraft.app.Dispatcher;
import spiralcraft.app.Message;
import spiralcraft.app.Parent;
import spiralcraft.app.Scaffold;
import spiralcraft.common.ContextualException;
import spiralcraft.common.LifecycleException;
import spiralcraft.common.Lifecycler;
import spiralcraft.lang.Focus;
import spiralcraft.lang.util.LangUtil;
import spiralcraft.log.Level;
import spiralcraft.log.Log;
import spiralcraft.util.ArrayUtil;
import spiralcraft.util.ListMap;

public class StandardContainer
  implements Container
{


  
  /** Call path segment for the only sibling, an error if there are more */
  public static final String ONLY=".";

  /** Call path segment for every sibling */
  public static final String ALL=CallContext.ALL;

  protected Log log;
  protected Component[] children;
  protected Level logLevel=Level.INFO;
  protected final Parent parent;
  protected ListMap<Message.Type,Integer> childSubscriptions;
  protected HashSet<Message.Type> subscribedTypes;
  protected HashMap<String,Integer> idMap;
  protected CallContext callContext;
  protected DispatchFilter dispatchFilter;
  protected List<Scaffold<?>> extChildren;

  public StandardContainer(Parent parent)
  { this.parent=parent;
  }
  
  public StandardContainer(Parent parent,Component[] children)
  { 
    this.parent=parent;
    this.children=children;
  }
  
  public void setLog(Log log)
  { this.log=log;
  }

  public void setLogLevel(Level level)
  { this.logLevel=level;
  }
  
  public void setChildScaffold(List<Scaffold<?>> extChildren)
  { this.extChildren=extChildren;
  }
  
  @Override
  public void bind(
    Focus<?> focusChain)
    throws ContextualException
  { 
    callContext=LangUtil.findInstance(CallContext.class,focusChain);
    resolveChildren(focusChain);
    bindChildren(focusChain);
  }
  
  @Override
  public Set<Message.Type> getSubscribedTypes()
  { return subscribedTypes;
  }
  
  public void setDispatchFilter(DispatchFilter filter)
  { this.dispatchFilter=filter;
  }
  
  /**
   * Override to generate/decorate children based on the exported data
   *   type
   * 
   * @param focusChain
   */
  protected final void resolveChildren(Focus<?> focusChain)
  {
  }
  
  protected final void bindChildren(Focus<?> focusChain)
    throws ContextualException
  { 
    if (children!=null || (extChildren!=null && !extChildren.isEmpty()))
    {
      int index=0;
      subscribedTypes=new HashSet<Message.Type>();

      if (children!=null)
      {
        for (Component child:children)
        { 
          bindChild(focusChain,child);
          linkChild(child,index);
          index++;
        }
      }
      
      if (extChildren!=null && !extChildren.isEmpty())
      { 
        children=ArrayUtil.expandBy
          (children!=null?children:new Component[0],extChildren.size());
        
        for (Scaffold<?> childScaffold:extChildren)
        { 
          Component child=childScaffold.bind(focusChain,parent);
          children[index]=child;
          linkChild(child,index);
          index++;
        }
      }
    }
    
  }
  
  protected void linkChild(Component child,int index)
  {
    String id=child.getId();
    if (id!=null)
    {  
      if (idMap==null)
      { idMap=new HashMap<String,Integer>();
      }
      idMap.put(id,index);
    }
    Message.Type[] types=child.getSubscribedTypes();
    if (types!=null)
    {
      if (childSubscriptions==null)
      { childSubscriptions=new ListMap<Message.Type,Integer>();
      }
    
      for (Message.Type type : types)
      { 
        childSubscriptions.add(type,index);
        subscribedTypes.add(type);
      }
    }
    
  }
  
  protected Focus<?> bindChild(Focus<?> context,Component child) 
    throws ContextualException
  { 
    child.setParent(parent);
    return child.bind(context);
  }

  @Override
  public Component getChild(
    int childNum)
  { 
    if (children!=null)
    { return children[childNum];
    }
    else
    { throw new IndexOutOfBoundsException(childNum+" >= 0");
    }
  }


  @Override
  public int getChildCount()
  { 
    if (children!=null)
    { return children.length;
    }
    else
    { return 0;
    }
  }


  @Override
  public Component[] getChildren()
  { return children;
  }
  



  @Override
  public void start()
    throws LifecycleException
  { Lifecycler.start(children);
  }


  @Override
  public void stop()
    throws LifecycleException
  { Lifecycler.stop(children);
  }

 
  protected RuntimeException segmentNotFound(String key,int count)
  {
    return new RuntimeException
      (new ContextualException
        ("Call path segment '"+key+"' not found among "+count
        ,parent.asComponent().getDeclarationInfo()
        )
      );
  }

  /**
   * The next segment of the path of a call, or null if the message is not a
   *   call or its path ends here
   */
  protected final String callSegment(Message message)
  {
    return message.getType()==CallMessage.TYPE && callContext!=null
      ?callContext.getNextSegment()
      :null;
  }

  /**
   * The position a call path segment stands for among a number of siblings:
   *   "$n" for the n'th, "." for the only one
   *
   * @return The position, -1 if there is none, or null if the segment is an
   *   id
   */
  protected static final Integer position(String segment,int count)
  {
    if (segment.equals(ONLY))
    { return count==1?0:-1;
    }
    if (!segment.startsWith("$"))
    { return null;
    }
    try
    {
      int index=Integer.parseInt(segment.substring(1));
      return index<count?index:-1;
    }
    catch (NumberFormatException x)
    { return -1;
    }
  }

  private int resolveCallIndex(String segment)
  {
    Integer index=position(segment,children.length);
    if (index==null && idMap!=null)
    { index=idMap.get(segment);
    }
    if (index==null || index<0)
    { throw segmentNotFound(segment,children.length);
    }
    return index;
  }

  private void relayCall(Dispatcher dispatcher,Message message,int index)
  {
    callContext.descend();
    try
    { dispatcher.relayMessage(children[index],index,message);
    }
    finally
    { callContext.ascend();
    }
  }
  
  /**
   * <p>Relay a message to the appropriate children
   *   as indicated by the message path.
   * </p>
   * 
   * <p>This method is called by a Component once the pre-order stage of
   *   its local message processing has been completed. When this method
   *   returns, the Component can complete the post-order stage of
   *   its local message processing.
   * </p>
   * 
   * @param dispatcher The dispatcher
   * @param message The message to relay
   *
   */
  @Override
  public void relayMessage(Dispatcher dispatcher,Message message)
  { 
    if (children!=null)
    {
      String segment;
      Integer index=dispatcher.getNextRoute();
      if (index!=null)
      { 
        if (logLevel.isFine())
        { log.log(Level.FINE,"Relaying "+message+" to child #"+index);
        }
        
        dispatcher.relayMessage(children[index],index,message);
      }
      else if ( (segment=callSegment(message))!=null)
      {
        if (segment.equals(ALL))
        {
          for (int i=0;i<children.length;i++)
          { relayCall(dispatcher,message,i);
          }
        }
        else
        { relayCall(dispatcher,message,resolveCallIndex(segment));
        }
      }
      else if (message.isMulticast())
      { 
        if (logLevel.isFine())
        { 
          log.log
            (Level.FINE
            ,"Multicasting "+message+" to "+children.length+" children"
            );
        }
        
        boolean[] childMask
          =dispatchFilter==null
          ?null
          :dispatchFilter.childMask(dispatcher,message)
          ;
        for (int i=0;i<children.length;i++)
        { 
          if (childMask==null 
              || childMask[i]
             )
          { dispatcher.relayMessage(children[i],i,message);
          }
        }
      }
      else if (childSubscriptions!=null)
      {
        
        List<Integer> subscribers=childSubscriptions.get(message.getType());
        if (subscribers!=null)
        { 
          if (logLevel.isFine())
          { 
            log.log
              (Level.FINE,"Sending "+message+" to subscribers "+subscribers);
          }

          boolean[] childMask
            =dispatchFilter==null
            ?null
            :dispatchFilter.childMask(dispatcher,message)
            ;
          
          for (int i:subscribers)
          { 
            if (childMask==null 
                || childMask[i]
               )
            { dispatcher.relayMessage(children[i],i,message);
            }
          }
        }
        else
        {
          if (logLevel.isFine())
          { log.log(Level.FINE,"No subscribers for "+message);
          }
        }
        
      }
      else
      {
        
        if (logLevel.isFine())
        { log.log(Level.FINE,"Branch complete for "+message);
        }

      }
    }
    else
    { 
      if (logLevel.isFine())
      { log.log(Level.FINE,"No children to relay "+message);
      }
    }
  }
  


}
