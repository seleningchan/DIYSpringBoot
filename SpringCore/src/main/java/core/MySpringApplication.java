package core;

import com.sun.jdi.InvocationException;
import core.annotations.*;

import java.io.File;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class MySpringApplication {
    public static boolean ENABLE_LOG = true;
    private List<Object> beans;
    private Object[] proxyBeans;
    private CommandLineRunner runner;

    public static void run(Class main){
        MySpringApplication mySpringApplication = new MySpringApplication();

        try {
            mySpringApplication.createBeans(main);

            mySpringApplication.aop();

            mySpringApplication.di();

            mySpringApplication.post();

            log("My spring init successfully");

            if (mySpringApplication.runner != null) {
                mySpringApplication.runner.run();
            }
        }catch (Exception e){
            e.printStackTrace();
        }
    }

    private Stream<Class> loadClasses(Class main) throws MalformedURLException, ClassNotFoundException {
        URL resource = main.getResource("");
        File baseDir = new File(resource.getFile());
        Queue<File> dirs = new LinkedList<>();
        dirs.add(baseDir);

        int offset = main.getResource("/").getPath().length();
        Stream.Builder<Class> classesBuilder = Stream.builder();
        while (!dirs.isEmpty()){
            File temp = dirs.poll();
            for (File f : temp.listFiles()){
                if(f.isDirectory()){
                    dirs.add(f);
                }else {
                    if(f.getName().endsWith(".class")){
                        String className = f.toURI().toURL().getPath()
                                .substring(offset).replaceAll("/",".")
                                .replace(".class", "");
                        if(!className.contains("core")){
                            Class cls = main.getClassLoader().loadClass(className);
                            log("load class: "+cls.getName());
                            classesBuilder.accept(cls);
                        }
                    }
                }
            }
        }
        return classesBuilder.build();
    }

    private void createBeans(Class main) throws MalformedURLException, ClassNotFoundException {
        beans = loadClasses(main).filter(cls-> Arrays.stream(cls.getAnnotations())
                .anyMatch(a-> a instanceof Component))
                .map(cls->{
                    try{
                        return cls.getConstructor().newInstance();
                    }catch (InstantiationException | NoSuchMethodException e){
                       throw new IllegalArgumentException();
                    } catch (InvocationTargetException e) {
                        throw new RuntimeException(e);
                    } catch (IllegalAccessException e) {
                        throw new RuntimeException(e);
                    }
                }).collect(Collectors.toList());

        runner = (CommandLineRunner) beans.stream().filter(
                bean->Arrays.stream(bean.getClass().getInterfaces())
                .anyMatch(i->i.equals(CommandLineRunner.class))
        ).findFirst().orElse(null);
    }

    private void aop(){
        Stream.Builder<MyAop> myAopBuilder = Stream.builder();
        for (Object bean:beans){
            boolean isAspect = Arrays.stream(bean.getClass().getAnnotations())
                    .anyMatch(a-> (a instanceof Aspect));
            if(isAspect){
                for (Method method:bean.getClass().getMethods()){
                    for (Annotation a:method.getAnnotations()){
                        String pointCut = null;
                        AdviceEnum advice = null;
                        if(a instanceof Before){
                            pointCut = ((Before)a).value();
                            advice = AdviceEnum.BEFORE;
                        }
                        if(a instanceof After){
                            pointCut = ((After)a).value();
                            advice = AdviceEnum.AFTER;
                        }
                        if(pointCut!=null){
                            int sep = pointCut.lastIndexOf(".");
                            String targetClass = pointCut.substring(0,sep);
                            String targetMethod = pointCut.substring(sep+1);
                            myAopBuilder.accept(new MyAop(targetClass, targetMethod, bean, advice, method));
                        }
                    }
                }
            }
        }

        Map<String, Map<String, List<MyAop>>> clsMethodAopMapping = myAopBuilder.build()
                .collect(Collectors.groupingBy(MyAop::getTarget, Collectors.groupingBy(MyAop::getTargetMethod)));
        proxyBeans = new Object[beans.size()];
        for (int i=0;i<beans.size();i++){
            Object bean = beans.get(i);
            String clsName = bean.getClass().getName();
            if(clsMethodAopMapping.containsKey(clsName)){
                Class[] interfaces = bean.getClass().getInterfaces();
                if(interfaces.length>0){
                    Object proxyInstance = Proxy.newProxyInstance(bean.getClass().getClassLoader(),
                            interfaces,(proxy, method,args)->{
                                String methodName = method.getName();
                                List<MyAop> aops = clsMethodAopMapping.get(clsName).get(methodName);
                                runAop(aops, AdviceEnum.BEFORE, method, args);
                                Object res = method.invoke(bean, args);
                                runAop(aops, AdviceEnum.AFTER, method, args);
                                return  res;
                            });
                    proxyBeans[i]=proxyInstance;
                }
            }
        }
    }

    private void runAop(List<MyAop> aops, AdviceEnum advice, Method method, Object... args){
        if(aops!=null){
            aops.stream().filter(a->a.getAdvice()==advice)
                    .forEach(aop->{
                        try{
                            aop.getMethod().invoke(aop.getAspect(), method, args);
                        }catch (IllegalAccessException |IllegalArgumentException | InvocationTargetException e){
                            throw new IllegalStateException(e);
                        }
                    });
        }
    }

    //beans里面是所有的class
    private void di() throws IllegalArgumentException, IllegalAccessException{
        for(Object bean: beans){
            for (Field field:bean.getClass().getDeclaredFields()){
                if(Arrays.stream(field.getAnnotations()).anyMatch(a->(a instanceof Autowired))){
                    Class fCls = field.getType();
                    Object requiredBean;
                    if(fCls.isInterface()){
                        requiredBean = getRequiredInterfaceBean(fCls);
                    }else {
                        requiredBean = getRequiredBean(fCls);
                    }
                    if(requiredBean!=null){
                        field.setAccessible(true);
                        field.set(bean, requiredBean);
                    }
                    log(String.format("Field %s has annotation Autowired, execute di, %s",field.toString(),requiredBean));
                }
            }
        }
    }

    private void post() throws IllegalAccessException, IllegalArgumentException, InvocationTargetException{
        log("Start Post Process");
        for (Object bean: beans){
            for (Method method : bean.getClass().getMethods()){
                if(Arrays.stream(method.getAnnotations()).anyMatch(a->(a instanceof PostConstruct))){
                    method.setAccessible(true);
                    method.invoke(bean);
                }
            }
        }
    }

    //serviceimpl含有一个代理类？
    private Object getRequiredInterfaceBean(Class cls){
        for (int i=0; i<beans.size();i++){
            Object bean = beans.get(i);
            for(Class beanI : bean.getClass().getInterfaces()){
                if(beanI.equals(cls)){
                    return proxyBeans[i]!=null?proxyBeans[i]:bean;
                }
            }
        }
        return null;
    }

    private Object getRequiredBean(Class cls){
        return beans.stream().filter(bean->bean.getClass().equals(cls))
                .findFirst().orElse(null);
    }

    private static void log(Object msg){
        if(ENABLE_LOG){
            System.out.println("=================Debug start=================");
            System.out.println(msg);
            System.out.println("=================Debug end=================");
        }
    }
}







































