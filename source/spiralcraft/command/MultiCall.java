package spiralcraft.command;

import java.util.ArrayList;
import java.util.List;

/**
 * <p>A Call that any number of targets may answer. Keeps every result, in the
 *   order the targets were reached.
 * </p>
 */
public class MultiCall<Tcontext,Tresult>
  extends Call<Tcontext,Tresult>
{
  private final List<Tresult> results=new ArrayList<Tresult>();
  private Exception exception;

  public MultiCall(String verb,Tcontext context)
  { super(verb,context);
  }

  @Override
  public void setResult(Tresult result)
  { results.add(result);
  }

  public List<Tresult> getResults()
  { return results;
  }

  /**
   * Keeps the first exception, with the later ones suppressed under it. Null,
   *   from a target that succeeded, changes nothing.
   */
  @Override
  public void setException(Exception exception)
  {
    if (this.exception==null)
    { this.exception=exception;
    }
    else if (exception!=null && exception!=this.exception)
    { this.exception.addSuppressed(exception);
    }
  }

  public Exception getException()
  { return exception;
  }
}
