package demo.di;

import core.annotations.Component;

@Component
public class HelloWorld {
    public String hello(){
        return "Hello world";
    }
}
