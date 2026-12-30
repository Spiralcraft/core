//
// Copyright (c) 2026 Michael Toth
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
package spiralcraft.app;

import java.net.URI;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import spiralcraft.common.ContextualException;
import spiralcraft.common.namespace.ContextualName;
import spiralcraft.lang.BindException;
import spiralcraft.lang.Channel;
import spiralcraft.lang.Focus;
import spiralcraft.lang.Functor;
import spiralcraft.lang.Reflector;
import spiralcraft.lang.SimpleFocus;
import spiralcraft.lang.reflect.BeanReflector;
import spiralcraft.lang.spi.AbstractFunctorChannel;
import spiralcraft.lang.spi.GenericReflector;
import spiralcraft.lang.spi.SimpleChannel;
import spiralcraft.lang.spi.ThreadLocalChannel;
import spiralcraft.util.Path;

/**
 * <p>Members that one component uses and another, which is not its parent,
 *   responds to. A component above both, the publisher, publishes the
 *   interface under its alias.
 * </p>
 *
 * <p>A client uses a member without params as a value, [my:Gigs].season, and
 *   one with params as a call, [my:Gigs].upcoming.(limit:=5). An argument
 *   named in brackets gives the call a context item:
 *   [my:Gigs].upcoming.([my:View]:=[my:View]).
 * </p>
 *
 * @see spiralcraft.app.components.Interchange
 * @see spiralcraft.app.kit.Responder
 */
public class Interface
{
  /**
   * The component that publishes the interface
   */
  public interface Publisher
  {
    /** What a call can put in the context of its responder */
    ContextItem[] getContextItems();

    /** Call the component at the end of a path from the publisher */
    Object call(Path path,String member,Object params);
  }

  private URI alias;
  private final Map<String,Member> members=new LinkedHashMap<>();
  private final Map<Member,Path> responders=new HashMap<>();
  private Component component;
  private Publisher publisher;

  public void setAlias(ContextualName alias)
  { this.alias=alias.getQName().toURIPath();
  }

  public URI getAliasURI()
  { return alias;
  }

  public void setMembers(Member[] members)
  {
    for (Member member:members)
    { this.members.put(member.getName(),member);
    }
  }

  public Component getComponent()
  { return component;
  }

  /**
   * @param component Where the paths of the responders start
   * @return A Focus on this interface, under its alias
   */
  public Focus<?> bind(Focus<?> focus,Component component,Publisher publisher)
    throws ContextualException
  {
    this.component=component;
    this.publisher=publisher;
    for (Member member:members.values())
    { member.bind(focus);
    }
    Focus<?> ret=focus.chain
      (new SimpleChannel<Interface>(reflect(),this,true));
    ret.addAlias(alias);
    return ret;
  }

  public Member getMember(String name)
    throws BindException
  {
    Member member=members.get(name);
    if (member==null)
    {
      throw new BindException
        (alias+" has no member '"+name+"', only "+members.keySet());
    }
    return member;
  }

  /**
   * Called by the one responder of a member, with its path from the publisher
   */
  public void respond(Member member,Path path)
    throws ContextualException
  {
    Path other=responders.put(member,path);
    if (other!=null)
    {
      throw new ContextualException
        (alias+" "+member.getName()+" has two responders, "+other+" and "+path);
    }
  }

  public void checkResponders()
    throws ContextualException
  {
    for (Member member:members.values())
    {
      if (!responders.containsKey(member))
      {
        throw new ContextualException
          (alias+": nothing responds to '"+member.getName()+"'");
      }
    }
  }

  private Reflector<Interface> reflect()
  {
    GenericReflector<Interface> reflector
      =new GenericReflector<Interface>(alias,Interface.class);
    for (Member member:members.values())
    {
      reflector.<Object>enhance
        (member.getName()
        ,null
        ,(source,focus,arguments) -> bindMember(member,focus)
        );
    }
    return reflector;
  }

  /**
   * A member that is a call resolves to its functor, and one that is a value
   *   to the call itself
   */
  @SuppressWarnings({"unchecked","rawtypes"})
  private Channel<Object> bindMember(Member member,Focus<?> focus)
    throws BindException
  {
    MemberFunctor functor=new MemberFunctor(member);
    return member.isCall()
      ?new SimpleChannel
        (BeanReflector.getInstance(MemberFunctor.class),functor,true)
      :functor.bindChannel(focus,new Channel<?>[0]);
  }

  public class MemberFunctor
    implements Functor<Object>
  {
    private final Member member;

    MemberFunctor(Member member)
    { this.member=member;
    }

    @Override
    public Channel<Object> bindChannel(Focus<?> focus,Channel<?>[] arguments)
      throws BindException
    { return new CallChannel(member,focus,arguments);
    }
  }

  private class CallChannel
    extends AbstractFunctorChannel<Object>
  {
    private final Member member;
    private final ThreadLocalChannel<Object> params;

    CallChannel(Member member,Focus<?> focus,Channel<?>[] arguments)
      throws BindException
    {
      super(member.getResultType());
      this.member=member;
      this.params
        =new ThreadLocalChannel<Object>
          (member.getParamsChannel().getReflector());
      bind(focus,arguments);
    }

    /**
     * Arguments assign the params, by name, and the context items, by [name].
     *   The Focus for them has no parent, so that they can't assign what is in
     *   the client's.
     */
    @Override
    protected void bindTarget(Focus<?> client)
      throws BindException
    {
      SimpleFocus<Object> target=new SimpleFocus<Object>(null,params);
      target.setNamespaceResolver(client.getNamespaceResolver());
      for (ContextItem item:publisher.getContextItems())
      { target.addFacet(item.publish(target));
      }
      super.bindTarget(target);
    }

    @Override
    protected Object retrieve()
    {
      params.push(member.getParamsChannel().get());
      try
      { return callWithItems(publisher.getContextItems(),0);
      }
      finally
      { params.pop();
      }
    }

    /**
     * Push the items from the one at the index on, and pop those that were
     *   pushed, whatever fails
     */
    private Object callWithItems(ContextItem[] items,int index)
    {
      if (index==items.length)
      {
        applyContextBindings();
        return publisher.call
          (responders.get(member),member.getName(),params.get());
      }
      items[index].push();
      try
      { return callWithItems(items,index+1);
      }
      finally
      { items[index].pop();
      }
    }

    @Override
    protected boolean store(Object val)
    { return false;
    }
  }
}
