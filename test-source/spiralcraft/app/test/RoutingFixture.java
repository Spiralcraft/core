package spiralcraft.app.test;

import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

import spiralcraft.app.CallMessage;
import spiralcraft.app.Component;
import spiralcraft.app.Dispatcher;
import spiralcraft.app.DisposeMessage;
import spiralcraft.app.InitializeMessage;
import spiralcraft.app.Message;
import spiralcraft.app.MessageHandlerChain;
import spiralcraft.app.State;
import spiralcraft.app.StateFrame;
import spiralcraft.app.kit.AbstractController;
import spiralcraft.app.kit.AbstractExpansionController;
import spiralcraft.app.kit.AbstractMessageHandler;
import spiralcraft.app.kit.CallHandler;
import spiralcraft.app.kit.ExpansionContainer;
import spiralcraft.app.kit.ExpansionState;
import spiralcraft.app.kit.SimpleMessageHandler;
import spiralcraft.app.kit.SimpleState;
import spiralcraft.app.kit.StandardDispatcher;
import spiralcraft.common.ContextualException;
import spiralcraft.lang.Binding;
import spiralcraft.lang.Channel;
import spiralcraft.lang.Expression;
import spiralcraft.lang.Focus;
import spiralcraft.lang.SimpleFocus;
import spiralcraft.lang.reflect.BeanReflector;
import spiralcraft.lang.spi.AbstractChannel;
import spiralcraft.service.AbstractService;
import spiralcraft.service.Application;
import spiralcraft.service.Service;
import spiralcraft.util.Path;
import spiralcraft.util.Sequence;

/**
 * <p>An Application of plain components and expansions, to show where a
 *   message or a call goes. Each check starts one, does one thing, and gives
 *   the components that answered as text: their id paths under the service,
 *   in order, then " = " and a call's result or " ! " and the failure.
 *   The verb "ask" answers; "down" calls down from the component it reaches.
 * </p>
 *
 * <pre>
 * service        (the only one, no id)
 *   box          a, b (b subscribes to the message)
 *   (no id)
 *   pos          two items with no idX: (no id)
 *   ids          items alpha, beta: left, right (subscribes): r1, r2
 *   one          item solo: (no id)
 *   none         no items: (no id)
 *   (no id)      item only: (no id)
 * </pre>
 */
public class RoutingFixture
{
  static class Ping
    extends Message
  {
    static final Type TYPE=new Type();

    Ping(boolean multicast)
    { this.multicast=multicast;
    }

    @Override
    public Type getType()
    { return TYPE;
    }
  }

  class Leaf
    extends AbstractController<SimpleState>
  {
    private final boolean inItem;
    private Channel<?> item;

    Leaf(String id,boolean inItem,Component ... contents)
    {
      setId(id);
      this.inItem=inItem;
      if (contents.length>0)
      { setContents(contents);
      }
    }

    Leaf subscribed()
    {
      subscribe(new Message.Type[] {Ping.TYPE});
      return this;
    }

    @Override
    protected Focus<?> bindImports(Focus<?> chain)
      throws ContextualException
    {
      item=chain.getSubject();
      return super.bindImports(chain);
    }

    private String path()
    { return getState().getIdPath().subsequence(1).format("/");
    }

    private void seen(String when)
    { frames.add(path()+when+(getState().isNewFrame()?"*":""));
    }

    private void lifecycle(String name)
    {
      if (inItem && ready.getCount()==0)
      { hits.add(name+":"+item.get());
      }
    }

    @Override
    protected void addHandlers()
    {
      super.addHandlers();
      addHandler(new SimpleMessageHandler
        (() -> hits.add(path()),Ping.TYPE,false));
      addHandler(new SimpleMessageHandler
        (() -> lifecycle("init"),InitializeMessage.TYPE,false));
      addHandler(new SimpleMessageHandler
        (() -> lifecycle("dispose"),DisposeMessage.TYPE,false));
      CallHandler calls=new CallHandler();


      calls.callInterface.add
        ("ask"
        ,(String failing) ->
          {
            hits.add(path());
            if (path().equals(failing) || "*".equals(failing))
            { throw new IllegalArgumentException("failed "+path());
            }
            return getState().getLocalId();
          }
        );

      calls.callInterface.add
        ("down"
        ,(String paths) ->
          { return down
              (paths
              ,(path,verb,context) -> callDown(path,verb,context)
              ,this::seen
              );
          }
        );
        
      addHandler(new CallWatch(this::seen));
      addHandler(calls);
    }
  }

  /** Notes each call a component handles, on its way or for itself */
  static class CallWatch
    extends AbstractMessageHandler
  {
    private final Consumer<String> seen;

    CallWatch(Consumer<String> seen)
    {
      super(CallMessage.TYPE);
      this.contextual=true;
      this.seen=seen;
    }

    @Override
    protected void doHandler
      (Dispatcher dispatcher,Message message,MessageHandlerChain next)
    {
      seen.accept("");
      next.handleMessage(dispatcher,message);
    }
  }

  interface Down
  {
    Object call(Path path,String verb,String argument);
  }

  /**
   * Calls down along each path of a list, "path,path", and gives the results
   *   or failures. "path>path" calls down from the component that the first
   *   one reaches.
   */
  private String down(String paths,Down down,Consumer<String> seen)
  {
    List<String> results=new ArrayList<String>();
    for (String path: paths.split(","))
    {
      int next=path.indexOf('>');
      try
      {
        results.add
          (String.valueOf
            (next<0
              ?down.call(Path.create(path),"ask",failing)
              :down.call
                (Path.create(path.substring(0,next))
                ,"down"
                ,path.substring(next+1)
                )
            )
          );
      }
      catch (RuntimeException x)
      { results.add("! "+describe(x));
      }
      seen.accept("'");
    }
    return String.join("; ",results);
  }

  class Items
    extends AbstractExpansionController<String[],String>
  {
    private volatile String[] items;
    private final boolean named;

    Items(String id,boolean named,String[] items,Component ... contents)
    {
      setId(id);
      this.named=named;
      this.items=items;
      setContents(contents);
    }

    @Override
    protected Channel<String[]> resolveCollection(Focus<?> chain)
    {
      return new AbstractChannel<String[]>
        (BeanReflector.<String[]>getInstance(String[].class))
      {
        @Override
        protected String[] retrieve()
        { return items;
        }

        @Override
        protected boolean store(String[] val)
        { return false;
        }
      };
    }

    @Override
    protected ExpansionContainer<String[],String> createChildContainer
      (Component[] children)
    {
      ExpansionContainer<String[],String> container
        =super.createChildContainer(children);
      container.setInitializeContent(true);
      if (named)
      { container.setIdX(new Binding<String>(Expression.<String>create(".")));
      }
      return container;
    }
  }

  class Root
    extends AbstractService
  {
    {
      addPeer
        (new Leaf
          ("box",false,new Leaf("a",false),new Leaf("b",false).subscribed())
        );
      addPeer(new Leaf(null,false));
      addPeer
        (new Items("pos",false,new String[] {"x","y"},new Leaf(null,true)));
      addPeer(ids);
      addPeer(new Items("one",true,new String[] {"solo"},new Leaf(null,true)));
      addPeer(new Items("none",true,new String[] {},new Leaf(null,true)));
      addPeer(new Items(null,true,new String[] {"only"},new Leaf(null,true)));

      CallHandler calls=new CallHandler();
      calls.callInterface.add
        ("down"
        ,(String paths) ->
          {
            return down
              (paths
              ,(path,verb,argument) -> callDown(state,path,verb,argument)
              ,this::seen
              );
          }
        );
      calls.callInterface.add("ask",(String argument) -> null);
      addHandler(new CallWatch(this::seen));
      addHandler(calls);

      addHandler(new AbstractMessageHandler(InitializeMessage.TYPE)
      {
        @Override
        protected void doHandler
          (Dispatcher dispatcher,Message message,MessageHandlerChain next)
        {
          next.handleMessage(dispatcher,message);
          state=dispatcher.getState();
          ready.countDown();
        }
      });
    }

    private void seen(String when)
    { frames.add("service"+when+(state.isNewFrame()?"*":""));
    }
  }

  private final List<String> hits
    =Collections.synchronizedList(new ArrayList<String>());
  /** The components that handled a call, "*" for a new frame, "'" after it */
  private final List<String> frames
    =Collections.synchronizedList(new ArrayList<String>());
  private String failing="";
  private final CountDownLatch ready=new CountDownLatch(1);
  private final Items ids
    =new Items
      ("ids"
      ,true
      ,new String[] {"alpha","beta"}
      ,new Leaf("left",true)
      ,new Leaf("right",true,new Leaf("r1",false),new Leaf("r2",false))
        .subscribed()
      );
  private final Application app=new Application();
  private volatile State state;

  /** Call "ask" on a path */
  public static String call(String path)
  { return new RoutingFixture().run(path,"",null,null);
  }

  /** Call "ask" on a path, the component at another path failing, or all */
  public static String callFailing(String path,String failing)
  { return new RoutingFixture().run(path,failing,null,null);
  }

  /** Call down along paths from the component at another */
  public static String down(String from,String paths)
  { return new RoutingFixture().runDown(from,paths,"");
  }

  /** The same, the component at a path failing */
  public static String downFailing(String from,String paths,String failing)
  { return new RoutingFixture().runDown(from,paths,failing);
  }

  /** The components that handle the calls when one calls down, in order */
  public static String downFrames(String from,String paths)
  {
    RoutingFixture fixture=new RoutingFixture();
    fixture.runDown(from,paths,"");
    return String.join(" ",fixture.frames);
  }

  /** Send a multicast message along a path of indices under the service */
  public static String multicast(String indices)
  { return new RoutingFixture().run(null,"",new Ping(true),indices);
  }

  /** Send a message that is not multicast along a path of indices */
  public static String single(String indices)
  { return new RoutingFixture().run(null,"",new Ping(false),indices);
  }

  /** The items of "ids" change, then a call is the first to reach them */
  public static String callAfter(String items,String path)
  { return new RoutingFixture().change(items).run(path,"",null,null);
  }

  /** The items of "ids" change, then a message is the first to reach them */
  public static String singleAfter(String items,String indices)
  {
    return new RoutingFixture().change(items)
      .run(null,"",new Ping(false),indices);
  }

  /** The id path of a state, if it is kept and a call by it answers there */
  public static String idPath(String indices)
  {
    RoutingFixture fixture=new RoutingFixture();
    return fixture.with
      (() ->
        {
          State target=fixture.find(indices);
          Sequence<String> path=target.getIdPath();
          if (target.getIdPath()!=path)
          { return "computed twice";
          }
          fixture.app.call(new Path(path.toArray(),false),"ask","");
          return path.format("/")+" -> "+fixture.hits;
        }
      );
  }

  /** The index path a state has of itself */
  public static String indexPath(String indices)
  {
    RoutingFixture fixture=new RoutingFixture();
    return fixture.with(() -> fixture.find(indices).getPath().format("."));
  }

  private State find(String indices)
  {
    State target=state;
    for (String index: indices.split("[.]"))
    { target=target.getChild(Integer.parseInt(index));
    }
    return target;
  }

  private String changed;

  private RoutingFixture change(String items)
  {
    this.changed=items;
    return this;
  }

  private String run
    (String path,String failing,Message message,String indices)
  {
    return with
      (() ->
        {
          if (changed!=null)
          {
            ids.items=changed.split(",");
            ((ExpansionState<?,?>) state.getChild(3)).invalidate();
          }
          String outcome="";
          try
          {
            if (path!=null)
            { outcome=" = "+app.call(path,"ask",failing);
            }
            else
            { send(message,indices);
            }
          }
          catch (RuntimeException x)
          { outcome=" ! "+describe(x);
          }
          return String.join(" ",hits)+outcome;
        }
      );
  }

  private String runDown(String from,String paths,String failing)
  {
    this.failing=failing;
    return with
      (() ->
        {
          Object result=app.call(from,"down",paths);
          return String.join(" ",hits)+" = "+result;
        }
      );
  }

  private void send(Message message,String indices)
  {
    String[] segments=("0."+indices).split("[.]");
    Integer[] path=new Integer[segments.length];
    for (int i=0;i<path.length;i++)
    { path[i]=Integer.valueOf(segments[i]);
    }
    new StandardDispatcher(true,new StateFrame())
      .dispatch(message,app,state.getParent(),new Sequence<Integer>(path));
  }

  private String describe(Throwable x)
  {
    while (x.getCause()!=null)
    { x=x.getCause();
    }
    return x.getMessage()
      +(x.getSuppressed().length>0?" +"+x.getSuppressed().length:"");
  }

  /** Run the Application around an action, which starts when it is ready */
  private String with(Supplier<String> action)
  {
    try
    {
      app.setServices(new Service[] {new Root()});
      app.bind(new SimpleFocus<Void>());
      Thread thread=new Thread(app,"RoutingFixture");
      thread.start();
      try
      {
        if (!ready.await(10,TimeUnit.SECONDS))
        { return "not started";
        }
        return action.get();
      }
      finally
      {
        app.terminate();
        thread.join(10000);
      }
    }
    catch (ContextualException | InterruptedException x)
    { throw new RuntimeException(x);
    }
  }
}
