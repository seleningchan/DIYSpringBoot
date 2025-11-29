package demo.aop;

import core.annotations.After;
import core.annotations.Aspect;
import core.annotations.Before;
import core.annotations.Component;

import java.lang.reflect.Method;

@Aspect
@Component
public class GreetingServiceAspect {
    @Before(value="demo.di.GreetingServiceImpl.greet")
    public void beforeAdvice(Method method, Object... args){
        System.out.println("Before method: "+method);
    }

    @After(value="demo.di.GreetingServiceImpl.greet")
    public void afterAdvice(Method method, Object... args){
        System.out.println("After method: "+method);
    }
}
