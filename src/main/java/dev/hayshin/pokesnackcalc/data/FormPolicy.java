package dev.hayshin.pokesnackcalc.data;

public final class FormPolicy {
   private FormPolicy() {
   }

   public static boolean collapseSpawnForms(DataIndex index, String speciesName) {
      if (index == null) {
         return false;
      }

      SpeciesInfo species = index.findSpecies(speciesName);
      return species != null && "unown".equals(species.key());
   }
}
