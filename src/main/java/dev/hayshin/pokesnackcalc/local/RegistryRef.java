package dev.hayshin.pokesnackcalc.local;

import java.util.Collection;
import java.util.function.Predicate;
import net.minecraft.util.Identifier;

/**
 * A block or fluid and the tags it belongs to, matched against spawn-file selectors the way Cobblemon's
 * {@code RegistryLikeCondition} does: {@code #ns:path} is a tag, anything else an id, and a missing namespace means
 * {@code minecraft}.
 */
public record RegistryRef(Identifier id, Predicate<Identifier> tags) {
   public boolean matches(String selector) {
      if (selector == null || selector.isBlank()) {
         return false;
      }

      String trimmed = selector.trim();
      if (trimmed.startsWith("#")) {
         Identifier tag = Identifier.tryParse(trimmed.substring(1));
         return tag != null && this.tags.test(tag);
      }

      Identifier wanted = Identifier.tryParse(trimmed);
      return wanted != null && wanted.equals(this.id);
   }

   public boolean matchesAny(Collection<String> selectors) {
      for (String selector : selectors) {
         if (this.matches(selector)) {
            return true;
         }
      }

      return false;
   }

   @Override
   public String toString() {
      return this.id.toString();
   }
}
