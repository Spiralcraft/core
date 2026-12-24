package spiralcraft.lang.test;

import java.net.URI;

import spiralcraft.common.ContextualException;
import spiralcraft.lang.Binding;
import spiralcraft.lang.Expression;
import spiralcraft.lang.SimpleFocus;

/**
 * Binds an expression that has a required type, and tells what came of it
 */
public class BindingFixture
{
  /** The value bound, as text, or the innermost failure */
  public static String bind(String x,String requiredTypeX)
  {
    try
    {
      Binding<Object> binding
        =new Binding<Object>(Expression.<Object>create(x))
          .requires(requiredTypeX);
      binding.bind(new SimpleFocus<Void>());
      return "bound "+binding.get();
    }
    catch (ContextualException failure)
    { return describe(failure);
    }
  }

  /** A text converted to the target type URI, then checked */
  public static String bindURI(String x,String requiredTypeX)
  {
    try
    {
      Binding<URI> binding
        =new Binding<URI>(Expression.<URI>create(x))
          .requires(requiredTypeX);
      binding.setTargetType(URI.class);
      binding.bind(new SimpleFocus<Void>());
      return "bound "+binding.get();
    }
    catch (ContextualException failure)
    { return describe(failure);
    }
  }

  private static String describe(Throwable x)
  {
    while (x.getCause()!=null)
    { x=x.getCause();
    }
    return x.getMessage();
  }
}
