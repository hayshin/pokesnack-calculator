package dev.hayshin.pokesnackcalc.client;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt;
import com.cobblemon.mod.common.client.gui.ProfileTransformType;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.RenderablePokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.cobblemon.mod.common.util.math.QuaternionUtilsKt;
import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Pokémon icons drawn with Cobblemon's own GUI model renderer, the one its PC boxes use, so every species and form that
 * Cobblemon (or an addon) registers shows up without bundled pictures.
 */
public final class PokemonModelIcons {
   /** How long each form shows when forms cycle. */
   private static final long FORM_CYCLE_MILLIS = 2500L;
   /** The PC slot is 25 px; the transform below is the PC's, scaled from that size. */
   private static final float PC_SLOT_SIZE = 25.0F;
   private static final float PC_STACK_SCALE = 2.5F;
   private static final float PC_MODEL_SCALE = 4.5F;
   /** The PC frame leaves room around the model; icons zoom in on its middle to use the box better. */
   private static final float ICON_ZOOM = 1.5F;
   /** Cobblemon's default block light for GUI models. */
   private static final int GUI_BLOCK_LIGHT = 13;
   private static final Quaternionf PC_ROTATION = QuaternionUtilsKt.fromEulerXYZDegrees(new Quaternionf(), new Vector3f(13.0F, 35.0F, 0.0F));
   private static final Map<String, Optional<Look>> BASE = new ConcurrentHashMap<>();
   private static final Map<String, List<Look>> FORMS = new ConcurrentHashMap<>();
   private static final Map<String, Optional<Look>> SPAWN_FORMS = new ConcurrentHashMap<>();
   private static final Map<Look, Look> SHINY = new ConcurrentHashMap<>();
   private static final Map<Look, FloatingState> STATES = new ConcurrentHashMap<>();
   private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

   private PokemonModelIcons() {
   }

   /** The species' standard look; null when Cobblemon doesn't know the species. */
   public static Look lookFor(SpeciesInfo species) {
      return species == null ? null : BASE.computeIfAbsent(species.resourceId(), id -> Optional.ofNullable(baseLook(species))).orElse(null);
   }

   /** Like {@link #lookFor(SpeciesInfo)}, but with {@code cycleForms} steps through the species' forms over time. */
   public static Look lookFor(SpeciesInfo species, boolean cycleForms) {
      if (!cycleForms || species == null) {
         return lookFor(species);
      }

      List<Look> looks = FORMS.computeIfAbsent(species.resourceId(), id -> formLooks(species));
      if (looks.size() <= 1) {
         return lookFor(species);
      }

      return looks.get((int)(System.currentTimeMillis() / FORM_CYCLE_MILLIS % looks.size()));
   }

   /** The look of one of the species' spawn forms, as {@link DataIndex#spawnFormOptions} lists them. */
   public static Look lookForSpawnForm(SpeciesInfo species, String formKey, String formLabel) {
      if (species == null) {
         return null;
      }

      if (formKey == null || "__base__".equals(formKey)) {
         return lookFor(species);
      }

      Look look = SPAWN_FORMS.computeIfAbsent(species.key() + "|" + formKey, key -> Optional.ofNullable(spawnFormLook(species, formKey, formLabel)))
         .orElse(null);
      return look != null ? look : lookFor(species);
   }

   /** {@code look} with the {@code shiny} aspect when {@code shiny} is set; {@code look} itself otherwise. Null-safe. */
   public static Look shiny(Look look, boolean shiny) {
      return look == null || !shiny || look.aspects().contains("shiny") ? look : SHINY.computeIfAbsent(look, base -> base.withAspect("shiny"));
   }

   /** Forgets every resolved look, after a data or resource reload. */
   public static void invalidate() {
      BASE.clear();
      FORMS.clear();
      SPAWN_FORMS.clear();
      SHINY.clear();
      STATES.clear();
   }

   /** Cache sizes for the session log: base looks, spawn-form looks and floating states. */
   public static String cacheSizes() {
      return "models=" + BASE.size() + ",modelForms=" + SPAWN_FORMS.size() + ",modelStates=" + STATES.size();
   }

   /**
    * Draws the model the way a PC slot does, scaled to a {@code width}×{@code height} box and clipped to it.
    *
    * @return false when there is nothing to draw, so the caller can fall back to another icon
    */
   public static boolean draw(DrawContext context, Look look, int x, int y, int width, int height, boolean animate) {
      if (look == null) {
         return false;
      }

      float size = Math.min(width, height);
      float unit = size / PC_SLOT_SIZE;
      MatrixStack matrices = context.getMatrices();
      enableTransformedScissor(context, x, y, x + width, y + height);
      matrices.push();

      try {
         float centerX = x + width / 2.0F;
         float centerY = y + height / 2.0F;
         matrices.translate(centerX, centerY, 0.0F);
         matrices.scale(ICON_ZOOM, ICON_ZOOM, 1.0F);
         matrices.translate(-centerX, -centerY, 0.0F);
         matrices.translate(centerX, y + (height - size) / 2.0F + unit, 0.0F);
         matrices.scale(PC_STACK_SCALE * unit, PC_STACK_SCALE * unit, 1.0F);
         float partialTicks = animate ? MinecraftClient.getInstance().getRenderTickCounter().getTickDelta(false) : 0.0F;
         PokemonGuiUtilsKt.drawProfilePokemon(
            look.renderable(),
            matrices,
            new Quaternionf(PC_ROTATION),
            PoseType.PROFILE,
            STATES.computeIfAbsent(look, item -> new FloatingState()),
            partialTicks,
            PC_MODEL_SCALE,
            ProfileTransformType.PROFILE,
            false,
            1.0F,
            1.0F,
            1.0F,
            1.0F,
            0.0F,
            0.0F,
            GUI_BLOCK_LIGHT
         );
         return true;
      } catch (Throwable error) {
         if (REPORTED.add(look.toString())) {
            SessionDiagnostics.error("model-icon", error);
         }

         return false;
      } finally {
         matrices.pop();
         context.disableScissor();
      }
   }

   /** {@link DrawContext#enableScissor} ignores the matrix stack, so map the box through it first. */
   private static void enableTransformedScissor(DrawContext context, float x1, float y1, float x2, float y2) {
      Matrix4f matrix = context.getMatrices().peek().getPositionMatrix();
      Vector3f from = matrix.transformPosition(new Vector3f(x1, y1, 0.0F));
      Vector3f to = matrix.transformPosition(new Vector3f(x2, y2, 0.0F));
      context.enableScissor(
         (int)Math.floor(Math.min(from.x, to.x)),
         (int)Math.floor(Math.min(from.y, to.y)),
         (int)Math.ceil(Math.max(from.x, to.x)),
         (int)Math.ceil(Math.max(from.y, to.y))
      );
   }

   private static Species cobblemonSpecies(SpeciesInfo species) {
      Identifier id = Identifier.tryParse(species.resourceId());
      Species found = id == null ? null : PokemonSpecies.getByIdentifier(id);
      return found != null ? found : PokemonSpecies.getByName(species.key());
   }

   private static Look baseLook(SpeciesInfo species) {
      Species cobblemon = cobblemonSpecies(species);
      return cobblemon == null ? null : new Look(cobblemon, Set.copyOf(lowercase(species.baseAspects())));
   }

   /** The base look, then one look per form with its own aspects. */
   private static List<Look> formLooks(SpeciesInfo species) {
      Look base = baseLook(species);
      if (base == null) {
         return List.of();
      }

      Set<Look> looks = new LinkedHashSet<>();
      looks.add(base);
      for (SpeciesInfo.FormInfo form : species.forms()) {
         if (!form.aspects().isEmpty()) {
            Set<String> aspects = new LinkedHashSet<>(base.aspects());
            aspects.addAll(form.aspects());
            looks.add(new Look(base.species(), Set.copyOf(aspects)));
         }
      }

      return List.copyOf(looks);
   }

   /**
    * Builds the Pokémon from the spawn's own {@code pokemon} expression, so Cobblemon works out the aspects; falls back
    * to the species form whose name is the form's label.
    */
   private static Look spawnFormLook(SpeciesInfo species, String formKey, String formLabel) {
      Look base = baseLook(species);
      if (base == null) {
         return null;
      }

      String expression = DataIndex.get().spawnFormExpression(species.key(), formKey);
      if (expression != null) {
         try {
            Pokemon pokemon = PokemonProperties.Companion.parse(expression).create();
            String lowerExpression = expression.toLowerCase(Locale.ROOT);
            Set<String> aspects = new LinkedHashSet<>();
            for (String aspect : pokemon.getAspects()) {
               // Gender and shininess are rolled at random unless the spawn asks for them.
               if (("female".equals(aspect) || "male".equals(aspect) || "shiny".equals(aspect)) && !lowerExpression.contains(aspect)) {
                  continue;
               }

               aspects.add(aspect);
            }

            return new Look(pokemon.getSpecies(), Set.copyOf(aspects));
         } catch (Throwable error) {
            if (REPORTED.add(expression)) {
               SessionDiagnostics.error("model-icon-form", error);
            }
         }
      }

      String label = SpeciesInfo.normalize(formLabel);
      for (SpeciesInfo.FormInfo form : species.forms()) {
         if (!form.aspects().isEmpty() && !label.isBlank() && label.equals(SpeciesInfo.normalize(form.name()))) {
            Set<String> aspects = new LinkedHashSet<>(base.aspects());
            aspects.addAll(form.aspects());
            return new Look(base.species(), Set.copyOf(aspects));
         }
      }

      return null;
   }

   private static List<String> lowercase(List<String> values) {
      List<String> result = new ArrayList<>();
      for (String value : values) {
         if (value != null && !value.isBlank()) {
            result.add(value.toLowerCase(Locale.ROOT));
         }
      }

      return result;
   }

   /** A species and its aspects: what Cobblemon needs to pick the model, its variation and texture. */
   public record Look(Species species, Set<String> aspects, RenderablePokemon renderable) {
      Look(Species species, Set<String> aspects) {
         this(species, aspects, new RenderablePokemon(species, aspects, ItemStack.EMPTY));
      }

      /** A new look with one more aspect, such as {@code shiny}. */
      public Look withAspect(String aspect) {
         Set<String> more = new LinkedHashSet<>(this.aspects);
         more.add(aspect.toLowerCase(Locale.ROOT));
         return new Look(this.species, Set.copyOf(more));
      }

      @Override
      public boolean equals(Object other) {
         return other instanceof Look look && this.species == look.species && this.aspects.equals(look.aspects);
      }

      @Override
      public int hashCode() {
         return System.identityHashCode(this.species) * 31 + this.aspects.hashCode();
      }

      @Override
      public String toString() {
         return this.species.getResourceIdentifier() + " " + this.aspects;
      }
   }
}
