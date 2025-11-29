package demo;

import core.CommandLineRunner;
import core.annotations.Autowired;
import core.annotations.Component;
import demo.di.GreetingService;
import core.MySpringApplication;

@Component
public class MySpring implements CommandLineRunner {
    @Autowired
    private GreetingService greetingService;

    public static void main(String[] args){
        MySpringApplication.ENABLE_LOG = false;
        MySpringApplication.run(MySpring.class);
    }
    @Override
    public void run(){
        System.out.println("Now the application is running");
        System.out.println("This is my spring");
        greetingService.greet();
    }
}
