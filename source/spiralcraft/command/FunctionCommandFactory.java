package spiralcraft.command;

public abstract class FunctionCommandFactory<Tcontext,Tresult>
  extends AbstractCommandFactory<Void,Tcontext,Tresult>
{

  @Override
  public Command<Void, Tcontext, Tresult> command()
  {
    return new CommandAdapter<Void,Tcontext,Tresult>()
      {
        @Override
        protected void run()
        { setResult(FunctionCommandFactory.this.apply(getContext()));
        }
      };
  }
  
  public abstract Tresult apply(Tcontext context);

}
