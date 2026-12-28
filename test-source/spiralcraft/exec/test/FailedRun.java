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
package spiralcraft.exec.test;

import java.nio.file.Files;
import java.nio.file.Path;

import spiralcraft.exec.ExecutionException;
import spiralcraft.exec.Executor;

/**
 * <p>Launches something that does not exist, with a log file, for
 *   ExecutorTest.assy.xml.
 * </p>
 */
public class FailedRun
{
  /**
   * <p>What the log file holds after the launch has failed.
   * </p>
   */
  public static String logged()
    throws Exception
  {
    Path folder=Files.createDirectories(Path.of("out","exec"));
    Path file=folder.resolve("failed.log");
    Files.deleteIfExists(file);
    try
    {
      Executor.launch
        ("--log","out/exec/failed","-Dtest.password=hush"
        ,"class:/spiralcraft/exec/test/NoSuchThing"
        );
    }
    catch (ExecutionException x)
    { return Files.readString(file);
    }
    throw new IllegalStateException("The launch did not fail");
  }
}
