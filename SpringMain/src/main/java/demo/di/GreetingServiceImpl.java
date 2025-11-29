package demo.di;

import core.annotations.Autowired;
import core.annotations.Component;
import core.annotations.PostConstruct;

@Component
public class GreetingServiceImpl implements GreetingService{

    @Autowired
    HelloWorld helloWorld;

    @PostConstruct
    public void post(){
        System.out.println("Greeting service impl is ready: "+helloWorld.hello());
    }
    @Override
    public void greet() {
        System.out.println("Simple greeting");
    }
}
