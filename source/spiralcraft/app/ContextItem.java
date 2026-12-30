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

import spiralcraft.common.ContextualException;
import spiralcraft.lang.Channel;
import spiralcraft.lang.Expression;
import spiralcraft.lang.Focus;
import spiralcraft.lang.Reflector;
import spiralcraft.lang.SimpleFocus;
import spiralcraft.lang.spi.ThreadLocalChannel;

/**
 * <p>A value that is in the context of what a call reaches, and that its
 *   client gives as an argument, by the name of its type: [my:View].
 * </p>
 *
 * <p>It is in place for the thread from the start of a call to its end. It is
 *   the client's choice, and so not a permission.
 * </p>
 *
 * @see Interface
 */
public class ContextItem
{
  private Expression<Reflector<Object>> type;
  private Channel<?> enclosing;
  private ThreadLocalChannel<Object> value;

  /**
   * The type, by whose name the item is found; a struct's is its alias, as in
   *   [#my:View]{ id:[@java:String] }.@type. An argument for it needs only
   *   the same fields. A null item is one that was not given, and an empty
   *   selection is an item with a null in it.
   */
  public void setType(Expression<Reflector<Object>> type)
  { this.type=type;
  }

  public Focus<?> bind(Focus<?> focus)
    throws ContextualException
  {
    Reflector<Object> reflector=focus.bind(type).get();
    URI name=reflector.getTypeURI();
    Focus<?> outer=focus.findFocus(name);
    enclosing=outer!=null?outer.getSubject():null;
    if (enclosing!=null
        && !reflector.isAssignableFrom(enclosing.getReflector())
       )
    {
      throw new ContextualException
        ("A context item is "+type.getText()+", and what is above it as "
          +name+" is another type");
    }

    value=new ThreadLocalChannel<Object>(reflector)
    {
      /** Outside any call that has it, what is in place above, or null */
      @Override
      protected Object retrieve()
      {
        return isInPlace()
          ?super.retrieve()
          :enclosing!=null?enclosing.get():null;
      }
    };
    return publish(focus);
  }

  /**
   * @return A Focus on this value, which has its type
   */
  Focus<?> publish(Focus<?> focus)
  { return new SimpleFocus<Object>(focus,value);
  }

  /**
   * Start a call, with what is in place now until an argument changes it
   */
  void push()
  { value.push(value.get());
  }

  void pop()
  { value.pop();
  }
}
