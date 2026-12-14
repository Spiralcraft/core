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
package spiralcraft.test;

import spiralcraft.common.ContextualException;
import spiralcraft.lang.Focus;
import spiralcraft.task.Chain;
import spiralcraft.task.Task;

/**
 * <p>Ensures that the chained task reports no exception: the counterpart of
 *   AssertFailure.
 * </p>
 *
 * <p>The test passes when the chain reports no exception. When it reports
 *   one, the test captures it: the exception is cleared, so it does not
 *   propagate, and a failed result carrying it goes to the TestGroup, so the
 *   group and its parents fail. With throwFailure the task also fails. A
 *   RuntimeException is captured the same way.
 * </p>
 */
public class AssertNoFailure
  extends Chain<Void,Void>
{
  private String name;
  protected TestGroup testGroup;
  protected boolean throwFailure;

  @Override
  public Focus<?> bind(Focus<?> focusChain)
    throws ContextualException
  {
    testGroup=TestGroup.find(focusChain);
    if (testGroup==null)
    { setLogTaskResults(true);
    }
    return super.bind(focusChain);
  }

  public void setName(String name)
  { this.name=name;
  }

  /**
   * Whether a chain that reports an exception also fails this task, besides
   *   failing the test
   */
  public void setThrowFailure(boolean throwFailure)
  { this.throwFailure=throwFailure;
  }

  @Override
  protected Task task()
  {
    return new ChainTask()
    {

      @Override
      protected void work()
        throws InterruptedException
      {
        TestResult result;
        try
        {
          super.work();
          Exception x=command.getException();
          if (x==null)
          { result=new TestResult(name,true,"No exception generated");
          }
          else
          {
            this.exception=null;
            result=new TestResult(name,false,"Exception generated",x);
          }
        }
        catch (RuntimeException x)
        { result=new TestResult(name,false,"Caught Exception",x);
        }

        if (testGroup!=null)
        { testGroup.addTestResult(result);
        }
        if (throwFailure && !result.getPassed())
        { addException(new TestFailedException(result,result.getException()));
        }
        addResult(result);
      }
    };
  }

}