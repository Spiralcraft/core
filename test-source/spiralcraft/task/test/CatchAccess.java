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
package spiralcraft.task.test;

import spiralcraft.lang.AccessException;
import spiralcraft.lang.BindException;
import spiralcraft.lang.Channel;
import spiralcraft.lang.ChannelFactory;
import spiralcraft.lang.Expression;
import spiralcraft.lang.Focus;
import spiralcraft.lang.spi.SourcedChannel;
import spiralcraft.lang.reflect.BeanReflector;

/**
 * <p>Gives the class name of the exception that evaluating its source
 *   throws, or null when it throws none: a test of an expression that must
 *   fail with a particular exception, which an AssertFailure, passing on
 *   any exception, does not show.
 * </p>
 */
public class CatchAccess<T>
  implements ChannelFactory<String,T>
{

  @Override
  public Channel<String> bindChannel
    (Channel<T> source
    ,Focus<?> focus
    ,Expression<?>[] arguments
    )
    throws BindException
  {
    return new SourcedChannel<T,String>
      (BeanReflector.<String>getInstance(String.class),source)
    {
      @Override
      protected String retrieve()
      {
        try
        { source.get();
        }
        catch (RuntimeException x)
        { return x.getClass().getName();
        }
        return null;
      }

      @Override
      protected boolean store(String val)
        throws AccessException
      { return false;
      }
    };
  }
}
