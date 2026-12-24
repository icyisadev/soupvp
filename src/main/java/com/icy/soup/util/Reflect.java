package com.icy.soup.util;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Tiny reflection helper so Soup compiles without the Flare / Bolt jars. */
public final class Reflect {

    private static final Map<Class<?>, Map<String, Method[]>> CACHE = new ConcurrentHashMap<>();

    private Reflect() {
    }

    /** Calls a public method by name; overloads are picked by the arguments. */
    public static Object call(Object target, String method, Object... args) throws Exception {
        return invoke(target.getClass(), target, method, args);
    }

    private static Object invoke(Class<?> type, Object target, String name, Object[] args) throws Exception {
        Method[] named = CACHE.computeIfAbsent(type, k -> new ConcurrentHashMap<>()).computeIfAbsent(name, n ->
                java.util.Arrays.stream(type.getMethods()).filter(m -> m.getName().equals(n)).toArray(Method[]::new));
        search:
        for (Method m : named) {
            Class<?>[] p = m.getParameterTypes();
            if (p.length != args.length) continue;
            for (int i = 0; i < p.length; i++) {
                if (args[i] != null && !p[i].isInstance(args[i])) continue search;
            }
            return m.invoke(target, args);
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    public static void clear() {
        CACHE.clear();
    }
}
