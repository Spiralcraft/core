package spiralcraft.app.kit;

import spiralcraft.app.Dispatcher;
import spiralcraft.app.Message;
import spiralcraft.app.MessageHandlerChain;

public class SimpleMessageHandler
  extends AbstractMessageHandler
{

  final Runnable action;
  
  public SimpleMessageHandler(Runnable action,Message.Type type,boolean contextual)
  { 
    this.action=action;
    this.type=type;
    this.contextual=contextual;
  }
  
  @Override
  protected void doHandler(
    Dispatcher dispatcher,
    Message message,
    MessageHandlerChain next)
  {
    action.run();
    next.handleMessage(dispatcher, message);    
  }


}