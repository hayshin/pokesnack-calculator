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

   public static void push(Object context) {
      if (context != null) {
         try {
            Object matrices = find(context.getClass(), "method_51448", "getMatrices", 0).invoke(context);
            find(matrices.getClass(), "method_22903", "push", 0).invoke(matrices);
            find(matrices.getClass(), "method_46416", "translate", 3).invoke(matrices, 0.0F, 0.0F, 900.0F);
            PUSH_DEPTH.set(PUSH_DEPTH.get() + 1);
         } catch (Throwable error) {
         }
      }
   }

   public static void pop(Object context) {
      int depth = PUSH_DEPTH.get();
      if (context != null && depth > 0) {
         try {
            Object matrices = find(context.getClass(), "method_51448", "getMatrices", 0).invoke(context);
            find(matrices.getClass(), "method_22909", "pop", 0).invoke(matrices);
         } catch (Throwable error) {
         } finally {
            PUSH_DEPTH.set(Math.max(0, depth - 1));
         }
      }
   }

   private static Method find(Class<?> type, String intermediaryName, String yarnName, int parameterCount) throws NoSuchMethodException {
      String cacheKey = type.getName() + "#" + intermediaryName + "/" + yarnName + "/" + parameterCount;
      Method cached = METHOD_CACHE.get(cacheKey);
      if (cached != null) {
         return cached;
      }

      for (Class current = type; current != null; current = current.getSuperclass()) {
         for (Method candidate : current.getDeclaredMethods()) {
            if (candidate.getParameterCount() == parameterCount && (candidate.getName().equals(intermediaryName) || candidate.getName().equals(yarnName))) {
               candidate.setAccessible(true);
               METHOD_CACHE.put(cacheKey, candidate);
               return candidate;
            }
         }
      }

      for (Method candidate : type.getMethods()) {
         if (candidate.getParameterCount() == parameterCount && (candidate.getName().equals(intermediaryName) || candidate.getName().equals(yarnName))) {
            METHOD_CACHE.put(cacheKey, candidate);
            return candidate;
         }
      }

      throw new NoSuchMethodException(type.getName() + "." + intermediaryName + "/" + yarnName + " (" + parameterCount + ")");
   }
}
