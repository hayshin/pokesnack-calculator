package dev.hayshin.pokesnackcalc.client;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class OverlayZ {
   private static final float Z = 900.0F;
   private static final ThreadLocal<Integer> PUSH_DEPTH = ThreadLocal.withInitial(() -> 0);
   private static final Map<String, Method> METHOD_CACHE = new ConcurrentHashMap<>();

   private OverlayZ() {
   }

   public static void push(Object value) {
      if (value != null) {
         try {
            Object value2 = find(value.getClass(), "method_51448", "getMatrices", 0).invoke(value);
            find(value2.getClass(), "method_22903", "push", 0).invoke(value2);
            find(value2.getClass(), "method_46416", "translate", 3).invoke(value2, 0.0F, 0.0F, 900.0F);
            PUSH_DEPTH.set(PUSH_DEPTH.get() + 1);
         } catch (Throwable error) {
         }
      }
   }

   public static void pop(Object value) {
      int number = PUSH_DEPTH.get();
      if (value != null && number > 0) {
         try {
            Object value2 = find(value.getClass(), "method_51448", "getMatrices", 0).invoke(value);
            find(value2.getClass(), "method_22909", "pop", 0).invoke(value2);
         } catch (Throwable error) {
         } finally {
            PUSH_DEPTH.set(Math.max(0, number - 1));
         }
      }
   }

   private static Method find(Class<?> type, String text, String value, int number) throws NoSuchMethodException {
      String text2 = type.getName() + "#" + text + "/" + value + "/" + number;
      Method method = METHOD_CACHE.get(text2);
      if (method != null) {
         return method;
      }

      for (Class type2 = type; type2 != null; type2 = type2.getSuperclass()) {
         for (Method method2 : type2.getDeclaredMethods()) {
            if (method2.getParameterCount() == number && (method2.getName().equals(text) || method2.getName().equals(value))) {
               method2.setAccessible(true);
               METHOD_CACHE.put(text2, method2);
               return method2;
            }
         }
      }

      for (Method method2 : type.getMethods()) {
         if (method2.getParameterCount() == number && (method2.getName().equals(text) || method2.getName().equals(value))) {
            METHOD_CACHE.put(text2, method2);
            return method2;
         }
      }

      throw new NoSuchMethodException(type.getName() + "." + text + "/" + value + " (" + number + ")");
   }
}
