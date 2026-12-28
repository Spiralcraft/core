//
//Copyright (c) 2026 Michael Toth
//Spiralcraft Inc., All Rights Reserved
//
//This package is part of the Spiralcraft project and is licensed under
//a multiple-license framework.
//
//You may not use this file except in compliance with the terms found in the
//SPIRALCRAFT-LICENSE.txt file at the top of this distribution, or available
//at http://www.spiralcraft.org/licensing/SPIRALCRAFT-LICENSE.txt.
//
//Unless otherwise agreed to in writing, this software is distributed on an
//"AS IS" basis, WITHOUT WARRANTY OF ANY KIND, either express or implied.
//
package spiralcraft.app.test;

import java.io.IOException;
import java.net.URI;

import spiralcraft.app.PathContext;
import spiralcraft.vfs.Resource;

/**
 * <p>For PathContextTest.assy.xml: what a PathContext for the folder of these
 *   tests finds, as "found", "nothing" or "refused".
 * </p>
 */
public class PathContextFixture
{
  private static final URI FOLDER=URI.create("class:/spiralcraft/app/test/");

  /**
   * <p>Content of a context which publishes it.
   * </p>
   */
  public static String published(String path)
    throws IOException
  { return content(context(true),path);
  }

  /**
   * <p>Content of a context which does not say whether it publishes any.
   * </p>
   */
  public static String unpublished(String path)
    throws IOException
  { return content(new PathContext(),path);
  }

  public static String code(String path)
    throws IOException
  {
    try
    { return result(context(false).resolveCode(path));
    }
    catch (IllegalArgumentException x)
    { return "refused";
    }
  }

  private static String content(PathContext context,String path)
    throws IOException
  {
    try
    { return result(context.resolveContent(path));
    }
    catch (IllegalArgumentException x)
    { return "refused";
    }
  }

  private static PathContext context(boolean publish)
  {
    PathContext context=new PathContext();
    context.setPublishContent(publish);
    context.setContentBaseURI(FOLDER);
    context.setDefaultCodeBaseURI(FOLDER);
    return context;
  }

  private static String result(Resource resource)
    throws IOException
  { return resource!=null && resource.exists()?"found":"nothing";
  }
}
