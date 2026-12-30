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
package spiralcraft.app.kit;

import spiralcraft.app.Interface;
import spiralcraft.app.Member;
import spiralcraft.common.ContextualException;
import spiralcraft.lang.Binding;
import spiralcraft.lang.Expression;
import spiralcraft.lang.Focus;
import spiralcraft.lang.kit.Callable;

/**
 * Responds to a member of an Interface for the component whose peer it is, by
 *   the evaluation of an expression. The params of the call are its subject.
 *
 * @see AbstractComponent#setResponders(Responder[])
 */
public class Responder
  extends AbstractComponent
{
  private Expression<Interface> source;
  private String memberName;
  private Expression<Object> result;
  private Member member;
  private Callable<Object,Object> work;

  /**
   * The interface, [my:Gigs]
   */
  public void setSource(Expression<Interface> source)
  { this.source=source;
  }

  /**
   * The name of the member. It is the id of the responder too, unless another
   *   is given.
   */
  public void setMember(String memberName)
  { this.memberName=memberName;
  }

  /**
   * The work, in place of the member's own
   */
  public void setResult(Expression<Object> result)
  { this.result=result;
  }

  @Override
  public String getId()
  { return super.getId()!=null?super.getId():memberName;
  }

  @Override
  protected Focus<?> bindImports(Focus<?> focus)
    throws ContextualException
  {
    focus=super.bindImports(focus);
    Interface target=focus.bind(source).get();
    member=target.getMember(memberName);
    Expression<Object> workX=result!=null?result:member.getResult();
    if (workX==null)
    {
      throw new ContextualException
        ("'"+memberName+"' has no result, here or in the interface"
        ,getDeclarationInfo()
        );
    }

    Binding<Object> binding=new Binding<Object>(workX);
    work=new Callable<Object,Object>
      (focus,member.getParamsChannel().getReflector(),binding);
    if (!member.returnsNothing()
        && !member.getResultType().isAssignableFrom(binding.getReflector())
       )
    {
      throw new ContextualException
        ("'"+memberName+"' gives "+binding.getReflector()
          +", declared "+member.getResultType()
        ,getDeclarationInfo()
        );
    }
    target.respond(member,getPathFrom(target.getComponent()));
    return focus;
  }

  @Override
  protected void addHandlers()
  {
    super.addHandlers();
    CallHandler handler=new CallHandler();
    handler.callInterface.add(memberName,this::respond);
    addHandler(handler);
  }

  private Object respond(Object params)
  {
    Object ret=work.evaluate(params);
    return member.returnsNothing()?null:ret;
  }
}
