package dev.hayshin.pokesnackcalc.calc;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.Identifier;
import net.minecraft.world.biome.Biome;

/**
 * The biomes the calculator can reason about, and which tags each biome belongs to.
 *
 * <p>In game this wraps the client's synced biome registry. Tests supply a plain map so the calculator can run
 * without a Minecraft client.
 */
public interface BiomeLookup {
   /** Every known biome id. */
   Set<Identifier> ids();

   /** Tag membership test for the given biome, or empty when the biome is unknown. */
   Optional<Predicate<Identifier>> tagMembership(Identifier biomeId);

   static BiomeLookup of(Registry<Biome> registry) {
      return new BiomeLookup() {
         @Override
         public Set<Identifier> ids() {
            return registry.getKeys().stream().map(RegistryKey::getValue).collect(Collectors.toSet());
         }

         @Override
         public Optional<Predicate<Identifier>> tagMembership(Identifier biomeId) {
            return registry.getEntry(RegistryKey.of(RegistryKeys.BIOME, biomeId))
               .map(entry -> tagId -> entry.isIn(TagKey.of(RegistryKeys.BIOME, tagId)));
         }
      };
   }

   /** A fixed lookup from biome id to the ids of the tags it belongs to. */
   static BiomeLookup ofTags(Map<Identifier, Set<Identifier>> tagsByBiome) {
      return new BiomeLookup() {
         @Override
         public Set<Identifier> ids() {
            return tagsByBiome.keySet();
         }

         @Override
         public Optional<Predicate<Identifier>> tagMembership(Identifier biomeId) {
            Set<Identifier> tags = tagsByBiome.get(biomeId);
            return tags == null ? Optional.empty() : Optional.of(tags::contains);
         }
      };
   }
}
