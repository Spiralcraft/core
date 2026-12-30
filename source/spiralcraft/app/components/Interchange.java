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
package spiralcraft.app.components;

import spiralcraft.app.ContextItem;
import spiralcraft.app.Interface;
import spiralcraft.app.kit.AbstractController;
import spiralcraft.app.kit.SimpleState;
import spiralcraft.common.ContextualException;
import spiralcraft.lang.Focus;
import spiralcraft.lang.util.LangUtil;
import spiralcraft.service.Application;
import spiralcraft.service.Service;
import spiralcraft.util.Path;

/**
 * Publishes interfaces to its contents, where one component responds to a
 *   member and others use it. It is a Service, so that an Application can
 *   hold it.
 *
 * @see spiralcraft.app.Interface
 */
public class Interchange
  extends AbstractController<SimpleState>
  implements Interface.Publisher,Service
{
  private Interface[] interfaces=new Interface[0];
  private ContextItem[] contextItems=new ContextItem[0];
  private Application application;

  public void setInterfaces(Interface[] interfaces)
  { this.interfaces=interfaces;
  }

  /**
   * What the client of any of the interfaces can put in the context of the
   *   responders
   */
  public void setContextItems(ContextItem[] contextItems)
  { this.contextItems=contextItems;
  }

  @Override
  public ContextItem[] getContextItems()
  { return contextItems;
  }

  @Override
  protected Class<SimpleState> getStateClass()
  { return SimpleState.class;
  }

  @Override
  protected Focus<?> bindImports(Focus<?> focus)
    throws ContextualException
  {
    focus=super.bindImports(focus);
    application=LangUtil.findInstance(Application.class,focus);

    // A Focus keeps what it has found, so what is bound here and may refer to
    //   the same name from above is bound above the Focus that publishes it
    Focus<?> above=focus;
    focus=above.chain(above.getSubject());
    for (ContextItem item:contextItems)
    { focus.addFacet(item.bind(above));
    }

    above=focus;
    focus=above.chain(above.getSubject());
    for (Interface i:interfaces)
    { focus.addFacet(i.bind(above,this,this));
    }
    return focus;
  }

  /**
   * Call from this component if the thread is in a message through it, and
   *   from the root if it is not, as when a page renders
   */
  @Override
  public Object call(Path path,String member,Object params)
  {
    if (stateReference.isInPlace())
    { return callDown(path,member,params);
    }
    try
    {
      return application.call
        (getPathFrom(application).append(path),member,params);
    }
    catch (ContextualException x)
    { throw new IllegalStateException("No call can start at the root",x);
    }
  }

  @Override
  protected void bindComplete(Focus<?> focus)
    throws ContextualException
  {
    super.bindComplete(focus);
    for (Interface i:interfaces)
    { i.checkResponders();
    }
  }
}
