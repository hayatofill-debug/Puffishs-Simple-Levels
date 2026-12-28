package com.omuraisu.puffishssimplelevels.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Objects;

public final class ClientMixinReflectionHelper {

    private ClientMixinReflectionHelper() {}

    public static Method findMethod(Class<?> type, String name) throws NoSuchMethodException {
        Objects.requireNonNull(type, "type");
        Class<?> current = type;
        while (current != null) {
            try {
                Method m = current.getDeclaredMethod(name);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchMethodException(type.getName() + "#" + name);
    }

    public static Field findField(Class<?> type, String name) throws NoSuchFieldException {
        Objects.requireNonNull(type, "type");
        Class<?> current = type;
        while (current != null) {
            try {
                Field f = current.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(type.getName() + "#" + name);
    }
}