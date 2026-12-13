package dev.hayshin.pokesnackcalc.local;

import dev.hayshin.pokesnackcalc.calc.BiomeLookup;
import dev.hayshin.pokesnackcalc.calc.BiomeMatcher;
import dev.hayshin.pokesnackcalc.data.SnackConfig;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.biome.Biome;

/**
 * Reads the client world around a snack spot the way Cobblemon's snack spawner reads the server world.
 *
 * <p>{@link #capture} copies blocks, light and biomes on the client thread. {@link Capture#resolve} then builds the
 * spawn positions on any thread. Sources mirrored: {@code Spawner.constrainArea}, {@code FixedAreaSpawner.getZoneInput},
 * {@code CobblemonSpawningZoneGenerator}, {@code AreaSpawnablePositionResolver}, the position calculators and
 * {@code SpawningZone}'s space, light and nearby-block helpers.
 */
public final class ClientWorldScanner {
   static final int RADIUS = 8;
   private static final Set<Identifier> SNACK_BLOCKS = Set.of(Identifier.of("cobblemon", "poke_snack"), Identifier.of("cobblemon", "poke_cake"));
   private static final TagKey<Block> SEES_SKY = TagKey.of(RegistryKeys.BLOCK, Identifier.of("cobblemon", "sees_sky"));

   private ClientWorldScanner() {
   }

   /** Where the snack goes: the looked-at snack, the spot a snack would be placed on the looked-at block, or the feet. */
   public record Anchor(BlockPos pos, boolean virtualSnack, boolean fromCrosshair) {
   }

   public static Anchor anchor(MinecraftClient client) {
      ClientPlayerEntity player = client.player;
      ClientWorld world = client.world;
      HitResult hit = player.raycast(player.getBlockInteractionRange(), 1.0F, false);
      if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
         BlockPos hitPos = blockHit.getBlockPos();
         BlockState state = world.getBlockState(hitPos);
         if (isSnack(state)) {
            return new Anchor(hitPos.toImmutable(), false, true);
         }

         BlockPos placed = state.isReplaceable() ? hitPos : hitPos.offset(blockHit.getSide());
         return new Anchor(placed.toImmutable(), true, true);
      }

      return new Anchor(player.getBlockPos().toImmutable(), true, false);
   }

   private static boolean isSnack(BlockState state) {
      return SNACK_BLOCKS.contains(Registries.BLOCK.getId(state.getBlock()));
   }

   /**
    * Copies the snack's spawn zone from the client world.
    *
    * @return the copy, or a failure message when the spot can't be scanned
    */
   public static Result capture(MinecraftClient client, Anchor anchor, WorldState worldState, SnackConfig config) {
      ClientWorld world = client.world;
      BlockState snack = anchor.virtualSnack() ? Registries.BLOCK.get(Identifier.of("cobblemon", "poke_snack")).getDefaultState() : null;
      if (snack != null && snack.isAir()) {
         snack = null;
      }

      BlockState virtualSnack = snack;
      BlockPos center = anchor.pos();
      java.util.function.Function<BlockPos, BlockState> stateAt = pos -> virtualSnack != null && pos.equals(center) ? virtualSnack : world.getBlockState(pos);

      // Spawner.constrainArea: find a start point near the centre, then centre the zone on it vertically.
      Integer validY = isValidStartPoint(stateAt, center) ? center.getY() : null;
      for (int offset = 1; validY == null && offset <= config.maxVerticalCorrectionBlocks(); offset++) {
         if (isValidStartPoint(stateAt, center.up(offset))) {
            validY = center.getY() + offset;
         } else if (isValidStartPoint(stateAt, center.down(offset))) {
            validY = center.getY() - offset;
         }
      }

      if (validY == null) {
         return Result.failure("No open spot near the snack: Cobblemon needs a block with open space above it.");
      }

      int size = RADIUS * 2 + 1;
      int baseX = center.getX() - RADIUS;
      int baseZ = center.getZ() - RADIUS;
      int baseY = Math.clamp(validY - size / 2, world.getBottomY(), world.getTopY());
      int height = Math.clamp(baseY + size, world.getBottomY(), world.getTopY()) - baseY;
      if (height < 1) {
         return Result.failure("The snack's zone is outside the world's height limits.");
      }

      for (int chunkX = baseX >> 4; chunkX <= (baseX + size) >> 4; chunkX++) {
         for (int chunkZ = baseZ >> 4; chunkZ <= (baseZ + size) >> 4; chunkZ++) {
            if (!world.getChunkManager().isChunkLoaded(chunkX, chunkZ)) {
               return Result.failure("Part of the snack's area isn't loaded on your client. Move closer and try again.");
            }
         }
      }

      BlockState[][][] states = new BlockState[size][height][size];
      int[][][] light = new int[size][height][size];
      int[][][] skyLight = new int[size][height][size];
      int[][] skyLevel = new int[size][size];
      @SuppressWarnings("unchecked")
      RegistryEntry<Biome>[][][] biomes = new RegistryEntry[size][height][size];
      BlockPos.Mutable pos = new BlockPos.Mutable();
      for (int x = 0; x < size; x++) {
         for (int z = 0; z < size; z++) {
            skyLevel[x][z] = world.getTopY();
            boolean canSeeSky = world.isSkyVisibleAllowingSea(pos.set(baseX + x, baseY + height - 1, baseZ + z));
            for (int y = height - 1; y >= 0; y--) {
               pos.set(baseX + x, baseY + y, baseZ + z);
               BlockState state = stateAt.apply(pos);
               states[x][y][z] = state;
               light[x][y][z] = world.getLightLevel(pos);
               skyLight[x][y][z] = world.getLightLevel(LightType.SKY, pos);
               biomes[x][y][z] = world.getBiome(pos);
               if (canSeeSky) {
                  skyLevel[x][z] = baseY + y;
               }

               if (state.getFluidState().isEmpty() && !state.isIn(SEES_SKY)) {
                  canSeeSky = false;
               }
            }
         }
      }

      // CobblemonSpawningZoneGenerator: living entities other than the player block nearby spots.
      double minDistance = config.minimumDistanceBetweenEntities();
      Box box = Box.of(new Vec3d(baseX + size / 2.0, baseY + height / 2.0, baseZ + size / 2.0), size + minDistance, height + minDistance, size + minDistance);
      List<NearbyEntity> entities = world.getOtherEntities(client.player, box, entity -> entity instanceof LivingEntity)
         .stream()
         .map(entity -> new NearbyEntity(entity.getName().getString(), entity.getX(), entity.getY(), entity.getZ()))
         .toList();

      BiomeLookup lookup = BiomeLookup.of(world.getRegistryManager().get(RegistryKeys.BIOME));
      return Result.success(new Capture(anchor, worldState, config, baseX, baseY, baseZ, size, height, states, light, skyLight, skyLevel, biomes, entities, lookup));
   }

   /**
    * Pokémon in the 3×3-chunk box Cobblemon counts toward the spawn cap ({@code Spawner.calculateSpawnActionsForArea}).
    * The client can't tell owned or busy Pokémon apart, which the server doesn't count, so this is an upper bound.
    */
   public static int nearbyPokemon(MinecraftClient client, BlockPos center) {
      Identifier pokemon = Identifier.of("cobblemon", "pokemon");
      Box box = Box.of(Vec3d.ofCenter(center), 48.0, 1000.0, 48.0);
      return client.world.getOtherEntities(null, box, entity -> pokemon.equals(Registries.ENTITY_TYPE.getId(entity.getType()))).size();
   }

   private static boolean isValidStartPoint(java.util.function.Function<BlockPos, BlockState> stateAt, BlockPos pos) {
      return stateAt.apply(pos.up()).canPathfindThrough(NavigationType.AIR) && !stateAt.apply(pos).isAir();
   }

   /** A capture, or why there is none. */
   public record Result(Capture capture, String failure) {
      static Result success(Capture capture) {
         return new Result(capture, null);
      }

      static Result failure(String message) {
         return new Result(null, message);
      }
   }

   /** The copied zone. Arrays are indexed {@code [x - baseX][y - baseY][z - baseZ]}. */
   public static final class Capture {
      private static final BlockState STONE = net.minecraft.block.Blocks.STONE.getDefaultState();
      private final Anchor anchor;
      private final WorldState world;
      private final SnackConfig config;
      private final int baseX;
      private final int baseY;
      private final int baseZ;
      private final int size;
      private final int height;
      private final BlockState[][][] states;
      private final int[][][] light;
      private final int[][][] skyLight;
      private final int[][] skyLevel;
      private final RegistryEntry<Biome>[][][] biomes;
      private final List<NearbyEntity> entities;
      private final BiomeLookup biomeLookup;
      private final Map<Identifier, BiomeMatcher> biomeMatchers = new HashMap<>();
      private final Map<Block, RegistryRef> blockRefs = new IdentityHashMap<>();

      Capture(
         Anchor anchor,
         WorldState world,
         SnackConfig config,
         int baseX,
         int baseY,
         int baseZ,
         int size,
         int height,
         BlockState[][][] states,
         int[][][] light,
         int[][][] skyLight,
         int[][] skyLevel,
         RegistryEntry<Biome>[][][] biomes,
         List<NearbyEntity> entities,
         BiomeLookup biomeLookup
      ) {
         this.anchor = anchor;
         this.world = world;
         this.config = config;
         this.baseX = baseX;
         this.baseY = baseY;
         this.baseZ = baseZ;
         this.size = size;
         this.height = height;
         this.states = states;
         this.light = light;
         this.skyLight = skyLight;
         this.skyLevel = skyLevel;
         this.biomes = biomes;
         this.entities = entities;
         this.biomeLookup = biomeLookup;
      }

      /**
       * Builds the snapshot: AreaSpawnablePositionResolver over the zone with Cobblemon's calculators in order.
       *
       * @param ignoreEntities skip the entity gap, to show what would spawn once nearby mobs are gone
       */
      public LocalSnapshot resolve(boolean ignoreEntities) {
         List<SpawnPosition> positions = new ArrayList<>();
         int blocked = 0;
         int[] blockedBy = new int[this.entities.size()];
         double minDistance = this.config.minimumDistanceBetweenEntities();
         for (int x = this.baseX; x < this.baseX + this.size; x++) {
            for (int y = this.baseY; y < this.baseY + this.height; y++) {
               for (int z = this.baseZ; z < this.baseZ + this.size; z++) {
                  PositionType type = this.calculatorFor(x, y, z);
                  if (type == null) {
                     continue;
                  }

                  boolean skipped = false;
                  if (!ignoreEntities) {
                     for (int i = 0; i < this.entities.size(); i++) {
                        if (this.entities.get(i).blocks(x, y, z, minDistance)) {
                           blockedBy[i]++;
                           skipped = true;
                        }
                     }
                  }

                  if (skipped) {
                     blocked++;
                  } else {
                     positions.add(this.position(type, x, y, z));
                  }
               }
            }
         }

         BlockPos anchorPos = this.anchor.pos();
         Vec3d snack = Vec3d.ofCenter(anchorPos);
         List<LocalSnapshot.Blocker> blockers = new ArrayList<>();
         for (int i = 0; i < this.entities.size(); i++) {
            if (blockedBy[i] > 0) {
               NearbyEntity entity = this.entities.get(i);
               blockers.add(new LocalSnapshot.Blocker(entity.name(), entity.distanceTo(snack.x, snack.y, snack.z), blockedBy[i]));
            }
         }

         blockers.sort(Comparator.comparingInt(LocalSnapshot.Blocker::spots).reversed().thenComparingDouble(LocalSnapshot.Blocker::distance));
         return new LocalSnapshot(
            anchorPos.getX(), anchorPos.getY(), anchorPos.getZ(), positions, this.world, blocked, blockers, this.anchor.virtualSnack(), ignoreEntities
         );
      }

      private PositionType calculatorFor(int x, int y, int z) {
         BlockState base = this.state(x, y, z);
         BlockState above = this.state(x, y + 1, z);
         if (isSolid(base) && isAir(above)) {
            return PositionType.GROUNDED;
         } else if (isSolid(base) && isWaterSource(above)) {
            return PositionType.SEAFLOOR;
         } else if (isSolid(base) && isLavaSource(above)) {
            return PositionType.LAVAFLOOR;
         }

         Predicate<BlockState> fluid = submergedFluid(base);
         if (fluid != null && fluid.test(this.state(x, y - 1, z)) && fluid.test(above)) {
            return PositionType.SUBMERGED;
         } else if (!base.getFluidState().isEmpty() && isAir(above)) {
            return PositionType.SURFACE;
         }

         return null;
      }

      private SpawnPosition position(PositionType type, int x, int y, int z) {
         BlockState base = this.state(x, y, z);
         int maxSpace = this.config.maxVerticalSpace();
         int height;
         int depth = 0;
         switch (type) {
            case GROUNDED -> height = this.heightSpace(x, y + 1, z, ClientWorldScanner::isAir, maxSpace);
            case SEAFLOOR -> height = this.heightSpace(x, y + 1, z, ClientWorldScanner::isWaterSource, maxSpace);
            case LAVAFLOOR -> height = this.heightSpace(x, y + 1, z, ClientWorldScanner::isLavaSource, maxSpace);
            case SURFACE -> {
               height = this.heightSpace(x, y + 1, z, ClientWorldScanner::isAir, maxSpace / 2);
               depth = this.depthSpace(x, y, z, state -> !state.getFluidState().isEmpty(), maxSpace / 2);
            }
            default -> {
               Predicate<BlockState> fluid = submergedFluid(base);
               int limit = (int)Math.ceil(maxSpace / 2.0F);
               height = this.heightSpace(x, y, z, fluid, limit);
               depth = this.depthSpace(x, y, z, fluid, limit);
            }
         }

         FluidState fluidState = base.getFluidState();
         RegistryRef fluid = fluidState.isEmpty()
            ? null
            : new RegistryRef(Registries.FLUID.getId(fluidState.getFluid()), tag -> fluidState.isIn(TagKey.of(RegistryKeys.FLUID, tag)));
         return new SpawnPosition(
            type,
            x,
            y,
            z,
            this.lightAt(this.light, x, y + 1, z),
            this.lightAt(this.skyLight, x, y + 1, z),
            this.inBounds(x, y + 1, z) && y + 1 >= this.skyLevel[x - this.baseX][z - this.baseZ],
            height,
            depth,
            this.biomeAt(x, y, z),
            this.blockRef(base),
            fluid,
            fluidState.isStill(),
            this.nearbyBlocks(x, y, z),
            (width, spawnHeight) -> this.hasSpace(type, base, x, y, z, width, spawnHeight)
         );
      }

      private BiomeMatcher biomeAt(int x, int y, int z) {
         RegistryEntry<Biome> entry = this.biomes[x - this.baseX][y - this.baseY][z - this.baseZ];
         Identifier id = entry.getKey().map(key -> key.getValue()).orElse(Identifier.of("minecraft", "plains"));
         return this.biomeMatchers.computeIfAbsent(id, key -> BiomeMatcher.create(this.biomeLookup, key.toString()).orElseThrow());
      }

      private RegistryRef blockRef(BlockState state) {
         return this.blockRefs.computeIfAbsent(
            state.getBlock(), block -> new RegistryRef(Registries.BLOCK.getId(block), tag -> state.isIn(TagKey.of(RegistryKeys.BLOCK, tag)))
         );
      }

      /** SpawningZone.nearbyBlocks: the clipped range reaches one block past the zone, which reads as stone. */
      private List<RegistryRef> nearbyBlocks(int centerX, int centerY, int centerZ) {
         int horizontal = this.config.nearbyBlocksHorizontal();
         int vertical = this.config.nearbyBlocksVertical();
         int minX = Math.max(centerX - horizontal, this.baseX);
         int minY = Math.max(centerY - vertical, this.baseY);
         int minZ = Math.max(centerZ - horizontal, this.baseZ);
         int maxX = Math.min(centerX + horizontal, this.baseX + this.size);
         int maxY = Math.min(centerY + vertical, this.baseY + this.height);
         int maxZ = Math.min(centerZ + horizontal, this.baseZ + this.size);
         Set<Block> blocks = new LinkedHashSet<>();
         Map<Block, BlockState> firstState = new IdentityHashMap<>();
         for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
               for (int z = minZ; z <= maxZ; z++) {
                  BlockState state = this.state(x, y, z);
                  if (blocks.add(state.getBlock())) {
                     firstState.put(state.getBlock(), state);
                  }
               }
            }
         }

         return blocks.stream().map(block -> this.blockRef(firstState.get(block))).toList();
      }

      private int heightSpace(int centerX, int centerY, int centerZ, Predicate<BlockState> condition, int maximum) {
         int space = 1;
         while (space <= maximum) {
            int y = centerY + space;
            if (y >= this.baseY + this.height || !condition.test(this.state(centerX, y, centerZ))) {
               return space;
            }

            space++;
         }

         return space;
      }

      private int depthSpace(int centerX, int centerY, int centerZ, Predicate<BlockState> condition, int maximum) {
         int space = 1;
         while (space <= maximum) {
            int y = centerY - space;
            if (y < this.baseY || !condition.test(this.state(centerX, y, centerZ))) {
               return space;
            }

            space++;
         }

         return space;
      }

      /** AreaSpawnablePosition.hasSpace with each position class's isSafeSpace. */
      private boolean hasSpace(PositionType type, BlockState base, int x, int y, int z, int width, int spawnHeight) {
         int sizeX = width > 0 ? width : 1;
         int sizeY = spawnHeight > 0 ? spawnHeight : 1;
         int minX = (int)Math.floor(x + 0.5 - (sizeX - 1) / 2.0F) - 1;
         int maxX = (int)Math.ceil(x + 0.5 + (sizeX + 1) / 2.0F) + 1;
         int maxY = (int)Math.ceil(y + (sizeY + 1) / 2.0F) + 1;
         int minZ = (int)Math.floor(z + 0.5 - (sizeX - 1) / 2.0F) - 1;
         int maxZ = (int)Math.ceil(z + 0.5 + (sizeX + 1) / 2.0F) + 1;
         for (int checkX = minX; checkX < maxX; checkX++) {
            for (int checkY = y + 1; checkY <= maxY; checkY++) {
               for (int checkZ = minZ; checkZ < maxZ; checkZ++) {
                  BlockState state = this.state(checkX, checkY, checkZ);
                  boolean safe = switch (type) {
                     case SEAFLOOR -> state.getFluidState().isIn(FluidTags.WATER);
                     case LAVAFLOOR -> state.getFluidState().isIn(FluidTags.LAVA);
                     case SUBMERGED -> state.getFluidState().getFluid() == base.getFluidState().getFluid();
                     default -> !state.isSolid();
                  };
                  if (!safe) {
                     return false;
                  }
               }
            }
         }

         return true;
      }

      private boolean inBounds(int x, int y, int z) {
         return x >= this.baseX && x < this.baseX + this.size && y >= this.baseY && y < this.baseY + this.height && z >= this.baseZ && z < this.baseZ + this.size;
      }

      private BlockState state(int x, int y, int z) {
         return this.inBounds(x, y, z) ? this.states[x - this.baseX][y - this.baseY][z - this.baseZ] : STONE;
      }

      private int lightAt(int[][][] values, int x, int y, int z) {
         return this.inBounds(x, y, z) ? values[x - this.baseX][y - this.baseY][z - this.baseZ] : 0;
      }
   }

   private static boolean isAir(BlockState state) {
      return state.isAir() || !state.isSolid() && !state.getFluidState().isIn(FluidTags.WATER) && !state.isIn(BlockTags.RAILS);
   }

   private static boolean isSolid(BlockState state) {
      return state.isSolid();
   }

   private static boolean isWaterSource(BlockState state) {
      return state.getFluidState().isIn(FluidTags.WATER) && state.getFluidState().isStill();
   }

   private static boolean isLavaSource(BlockState state) {
      return state.getFluidState().isIn(FluidTags.LAVA) && state.getFluidState().isStill();
   }

   /** SubmergedSpawnablePositionCalculator.getFluidCondition: water first, then lava. */
   private static Predicate<BlockState> submergedFluid(BlockState state) {
      if (isWaterSource(state)) {
         return ClientWorldScanner::isWaterSource;
      } else if (isLavaSource(state)) {
         return ClientWorldScanner::isLavaSource;
      }

      return null;
   }
}
