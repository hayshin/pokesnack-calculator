package dev.hayshin.pokesnackcalc.data;

public final class FormPolicy {
   private FormPolicy() {
   }

   public static boolean collapseSpawnForms(DataIndex index, String text) {
      if (index == null) {
         return false;
      }

      SpeciesInfo species = index.findSpecies(text);
      return species != null && "unown".equals(species.key());
   }
}
