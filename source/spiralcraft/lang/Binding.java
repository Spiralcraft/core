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
package spiralcraft.lang;

import spiralcraft.common.ContextualException;
import spiralcraft.lang.spi.ProxyChannel;
import spiralcraft.lang.util.LangUtil;

/**
 * <p>A bindable Expression that contextualizes the behavior of a component.
 * </p>
 * 
 * <p>Usually supplied to the component via a bean property as a result
 *   of the Expression text being supplied in a code artifact or
 *   configuration mechanism
 * </p>
 * 
 * @author mike
 *
 * @param <T>
 */
public class Binding<T>
  extends ProxyChannel<T>
  implements Channel<T>,Contextual
{

  public static final void bindArray(Binding<?>[] bindings,Focus<?> focus)
    throws ContextualException
  { 
    if (bindings!=null)
    {
      for (Binding<?> binding: bindings)
      { binding.bind(focus);
      }
    }    
  }
  
  private final Expression<T> expression;
  private Class<T> targetType;
  private Expression<Reflector<?>> requiredTypeX;
  
  public Binding(Expression<T> expression)
  { this.expression=expression;
  }
  
  public Binding(String expression)
    throws ParseException
  { this.expression=Expression.parse(expression);
  }
  
  /**
   * Create a pre-bound binding to
   * 
   * @param channel
   */
  public Binding(Channel<T> channel)
  { 
    this.channel=channel;
    this.expression=null;
  }
    
  public Expression<T> getExpression()
  { return expression;
  }
  
  public String getText()
  { return expression!=null?expression.getText():null;
  }
  
  public void setTargetType(Class<T> targetType)
  { 
    if (this.targetType!=null && this.targetType!=targetType)
    { throw new IllegalStateException("Cannot change targetType");
    }
    this.targetType=targetType;
  }
  
  /**
   * <p>Require the bound result to be assignable to a type, which bind()
   *   checks. The type is an Expression for a Reflector, such as
   *   "[@:class:/java/util/List]". Nothing is converted.
   * </p>
   *
   * <p>A namespace prefix in the text is resolved in the Focus given to
   *   bind(), so use an absolute URI, as above, for a type known in code.
   * </p>
   *
   * @return this Binding
   */
  public Binding<T> requires(String typeX)
  { return requires(Expression.<Reflector<?>>create(typeX));
  }

  /**
   * <p>Require the bound result to be assignable to the type that the
   *   Expression resolves to in the Focus given to bind()
   * </p>
   *
   * @return this Binding
   */
  public Binding<T> requires(Expression<Reflector<?>> typeX)
  {
    this.requiredTypeX=typeX;
    return this;
  }

  /**
   * <p>Obtain any required references from the Focus chain.
   * </p>
   * 
   * <p>If this method is called once successfully, attempting to call it again
   *   may result in an undefined state and should throw an exception.
   * </p>
   * 
   * @param focusChain
   * @return A Focus chained to the input that publishes the contents of
   *   the binding
   *   
   * @throws BindException If any resources are not found, or the result is
   *   not of the required type
   */  
  @Override
  public Focus<?> bind(Focus<?> focus)
    throws BindException
  { 
    Reflector<?> requiredType
      =requiredTypeX!=null?resolveRequiredType(focus):null;

    if (channel==null)
    { channel=focus.bind(expression);
    }
    if (targetType!=null)
    { channel=LangUtil.ensureType(channel,targetType,focus);
    }
    if (requiredType!=null
        && !requiredType.isAssignableFrom(channel.getReflector())
       )
    {
      throw new BindException
        ("Expected "+requiredTypeX.getText()+", not "
        +channel.getReflector().getTypeURI()+", from "+getText()
        );
    }
    return focus.chain(channel);
  }

  private Reflector<?> resolveRequiredType(Focus<?> focus)
    throws BindException
  {
    Channel<Reflector<?>> typeChannel=focus.bind(requiredTypeX);
    if (!typeChannel.isConstant()
        || !Reflector.class.isAssignableFrom(typeChannel.getContentType())
       )
    { throw new BindException("Not a type: "+requiredTypeX.getText());
    }
    return typeChannel.get();
  }

  public void reset()
  { 
    if (expression!=null)
    { 
      // Only non pre-bound expression can be reset
      channel=null;
    }
  }
  
  @Override
  public String toString()
  { return super.toString()+": "+expression+" => "+channel;
  }
}
