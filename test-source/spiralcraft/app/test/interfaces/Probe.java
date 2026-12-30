package spiralcraft.app.test.interfaces;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;

import spiralcraft.app.Component;
import spiralcraft.app.Container;
import spiralcraft.app.kit.AbstractComponent;
import spiralcraft.app.kit.ExpansionContainer;
import spiralcraft.lang.spi.ThreadLocalChannel;

/**
 * What the tests can't reach from an assembly
 */
public class Probe
{
  /**
   * Whether a repeating component has its items in place for this thread,
   *   which nothing public tells
   */
  public static boolean holdsItems(Component above,String id)
    throws ReflectiveOperationException
  {
    for (Component child:container(above).getChildren())
    {
      if (id.equals(child.getId()))
      {
        return ((ThreadLocalChannel<?>) read
          (ExpansionContainer.class,"collectionLocal",container(child)))
            .isInPlace();
      }
    }
    throw new IllegalArgumentException("No child "+id);
  }

  private static Container container(Component component)
    throws ReflectiveOperationException
  {
    return (Container) read
      (AbstractComponent.class,"childContainer",component);
  }

  private static Object read(Class<?> type,String name,Object source)
    throws ReflectiveOperationException
  {
    Field field=type.getDeclaredField(name);
    field.setAccessible(true);
    return field.get(source);
  }

  /** A component that does not route calls, of which core has none */
  public static Component unrouted()
  {
    return (Component) Proxy.newProxyInstance
      (Probe.class.getClassLoader()
      ,new Class<?>[] {Component.class}
      ,(proxy,method,arguments) -> method.isDefault()
        ?InvocationHandler.invokeDefault(proxy,method,arguments)
        :null
      );
  }
}
