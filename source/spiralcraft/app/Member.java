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

import spiralcraft.common.ContextualException;
import spiralcraft.lang.Binding;
import spiralcraft.lang.Channel;
import spiralcraft.lang.Expression;
import spiralcraft.lang.Focus;
import spiralcraft.lang.Reflector;
import spiralcraft.lang.reflect.BeanReflector;
import spiralcraft.lang.spi.SimpleChannel;

/**
 * A call, or a value, that an Interface offers. A responder does the work.
 *
 * @see Interface
 */
public class Member
{
  private static final Reflector<Object> NOTHING
    =BeanReflector.<Object>getInstance(Void.class);

  private String name;
  private Channel<Object> params=new SimpleChannel<Object>(NOTHING,null,true);
  private Binding<Object> paramsX;
  private Expression<Reflector<Object>> typeX;
  private Reflector<Object> type=NOTHING;
  private Expression<Object> result;

  public void setName(String name)
  { this.name=name;
  }

  public String getName()
  { return name;
  }

  /**
   * Makes the context of each call anew, to whose fields the arguments are
   *   assigned. A member without it is a value.
   */
  public void setParams(Binding<Object> paramsX)
  { this.paramsX=paramsX;
  }

  /**
   * The type of the result. Without it the member returns nothing.
   */
  public void setType(Expression<Reflector<Object>> typeX)
  { this.typeX=typeX;
  }

  /**
   * The work of a responder that has none of its own. It is bound there.
   */
  public void setResult(Expression<Object> result)
  { this.result=result;
  }

  public Expression<Object> getResult()
  { return result;
  }

  boolean isCall()
  { return paramsX!=null;
  }

  public boolean returnsNothing()
  { return type==NOTHING;
  }

  public Channel<Object> getParamsChannel()
  { return params;
  }

  public Reflector<Object> getResultType()
  { return type;
  }

  void bind(Focus<?> focus)
    throws ContextualException
  {
    if (paramsX!=null)
    {
      paramsX.bind(focus);
      params=paramsX;
    }
    if (typeX!=null)
    { type=focus.bind(typeX).get();
    }
  }
}
