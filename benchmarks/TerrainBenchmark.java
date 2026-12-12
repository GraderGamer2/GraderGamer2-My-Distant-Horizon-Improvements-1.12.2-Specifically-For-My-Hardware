import com.seibel.distanthorizons.api.enums.config.EDhApiDataCompressionMode;
import com.seibel.distanthorizons.api.enums.config.EDhApiWorldCompressionMode;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import com.seibel.distanthorizons.core.generation.DhLightingEngine;
import com.seibel.distanthorizons.core.pos.DhSectionPos;
import com.seibel.distanthorizons.core.sql.dto.FullDataSourceV2DTO;
import com.seibel.distanthorizons.core.util.FullDataPointUtil;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import testItems.wrappers.TestBiomeWrapper;
import testItems.wrappers.TestBlockStateWrapper;

import com.seibel.distanthorizons.core.dependencyInjection.SingletonInjector;
import com.seibel.distanthorizons.core.wrapperInterfaces.IWrapperFactory;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper;
import com.seibel.distanthorizons.core.sql.repo.AbstractDhRepo;
import com.seibel.distanthorizons.core.sql.repo.FullDataSourceV2Repo;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import java.util.function.LongSupplier;

/** Deterministic headless section operations. Only the database case uses a file-backed repository. */
public final class TerrainBenchmark {
    private static final long POS = DhSectionPos.encode(DhSectionPos.SECTION_BLOCK_DETAIL_LEVEL, 0, 0);
    private static final EDhApiDataCompressionMode CODEC = EDhApiDataCompressionMode.Z_STD_BLOCK;
    private static final com.sun.management.ThreadMXBean THREAD =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final int WARMUP = Integer.getInteger("warmup", 160);
    private static final int SAMPLES = Integer.getInteger("samples", 240);
    private static final int TIMED_BLOCKS = Integer.getInteger("blocks", 0);
    private static volatile long sink;

    // Restore exactly the same test biome and block wrappers when loading the stored section.
    private static final TestBiomeWrapper BIOME = new TestBiomeWrapper("benchmark:plains");
    private static final TestBlockStateWrapper[] BLOCKS = new TestBlockStateWrapper[14];

    private static ILevelWrapper bindWrappers() {
        ClassLoader loader = TerrainBenchmark.class.getClassLoader();
        IWrapperFactory factory = (IWrapperFactory) Proxy.newProxyInstance(loader,
                new Class<?>[] {IWrapperFactory.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getDelayedSetupComplete": return true;
                        case "getAirBlockStateWrapper": return BLOCKS[0];
                        case "deserializeBiomeWrapperOrGetDefault": return BIOME;
                        case "deserializeBlockStateWrapperOrGetDefault":
                            for (TestBlockStateWrapper block : BLOCKS)
                                if (block.getSerialString().equals(args[0])) return block;
                    }
                    throw new AssertionError(method);
                });
        SingletonInjector.INSTANCE.bind(IWrapperFactory.class, factory);
        return (ILevelWrapper) Proxy.newProxyInstance(loader, new Class<?>[] {ILevelWrapper.class},
                (proxy, method, args) -> { throw new AssertionError(method); });
    }

    private static FullDataSourceV2 tile(int width, int variant, boolean dense) throws Exception {
        FullDataSourceV2 t = FullDataSourceV2.createEmpty(POS);
        for (TestBlockStateWrapper block : BLOCKS) t.mapping.addIfNotPresentAndGetId(BIOME, block);
        Random r = new Random(1180221 + variant);
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < width; z++) {
                LongArrayList list = t.getColumnAtRelPos(x, z);
                int h = 64 + (x / 4 + z / 6) % 11 + r.nextInt(4) + variant;
                list.add(FullDataPointUtil.encode(0, 256 - h, h, (byte) 0, (byte) 15));
                int layers = dense ? 15 : 5;
                for (int n = 0; n < layers; n++) {
                    boolean cave = n == 2 && (x / 5 + z / 7) % 4 == 0;
                    int height = n == layers - 1 ? h : (n == 0 ? 1 : 1 + r.nextInt(4));
                    int id = cave ? 0 : (n == 0 ? 1 + variant : 3 + r.nextInt(11));
                    h -= height;
                    list.add(FullDataPointUtil.encode(id, height, h,
                            (byte) (dense ? r.nextInt(8) : 0), (byte) (n == 0 ? 15 : 0)));
                }
                t.setSingleColumn(list, x, z, EDhApiWorldGenerationStep.LIGHT,
                        EDhApiWorldCompressionMode.VISUALLY_EQUAL);
            }
        }
        t.isEmpty = false;
        return t;
    }

    private static FullDataSourceV2 overhangs() throws Exception {
        FullDataSourceV2 source = tile(64, 0, false);
        for (int x = 0; x < 64; x++) {
            for (int z = 0; z < 64; z++) {
                LongArrayList column = source.getColumnAtRelPos(x, z);
                // Carve a few shafts and stack transparent segments beneath some roofs.
                if ((x + 3 * z) % 11 == 0)
                    column.set(1, FullDataPointUtil.setId(column.getLong(1), 0));
                if ((x + 3 * z) % 13 == 0) {
                    column.set(2, FullDataPointUtil.setId(column.getLong(2), 0));
                    column.set(3, FullDataPointUtil.setId(column.getLong(3), 0));
                }
            }
        }
        return source;
    }

    private static long digest(FullDataSourceV2 t) {
        long hash = 1;
        for (LongArrayList column : t.dataPoints) {
            hash = hash * 31 + column.size();
            for (int j = 0; j < column.size(); j++) {
                long value = column.getLong(j);
                hash = hash * 31 + (value ^ (value >>> 32));
            }
        }
        return (hash * 31 + t.columnGenerationSteps.hashCode()) * 31 + t.columnWorldCompressionMode.hashCode();
    }

    private interface Task { int run(int iteration) throws Exception; }

    private static void measure(String name, Task task, LongSupplier checksum) throws Exception {
        if (!name.matches(System.getProperty("tasks", ".*"))) return;
        long sum = 0;
        if (TIMED_BLOCKS > 0) awaitTurn("WARMUP", name);
        for (int i = 0; i < WARMUP; i++) sum += task.run(i);
        for (int block = 0; block < Math.max(1, TIMED_BLOCKS); block++) {
            if (TIMED_BLOCKS > 0) awaitTurn("BLOCK", name);
            measureBlock(name, task, checksum, sum);
        }
    }

    private static void awaitTurn(String phase, String name) throws java.io.IOException {
        System.out.println(phase + "," + name);
        System.out.flush();
        if (System.in.read() != '1') throw new java.io.IOException("Missing benchmark coordinator");
    }

    private static void measureBlock(String name, Task task, LongSupplier checksum, long sum) throws Exception {
        long[] times = new long[SAMPLES];
        long before = THREAD.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < SAMPLES; i++) {
            long start = System.nanoTime();
            sum += task.run(i);
            times[i] = System.nanoTime() - start;
        }
        long allocated = (THREAD.getCurrentThreadAllocatedBytes() - before) / SAMPLES;
        sink = sum;
        long result = checksum.getAsLong();
        long elapsed = 0;
        for (long time : times) elapsed += time;
        Arrays.sort(times);
        System.out.printf(Locale.ROOT, "RESULT,%s,%.6f,%.6f,%.6f,%d,%016x%n",
                name, elapsed / (1e6 * SAMPLES), times[SAMPLES / 2] / 1e6,
                times[(int) Math.ceil(SAMPLES * .95) - 1] / 1e6, allocated, result);
    }

    private static void database(ILevelWrapper level, FullDataSourceV2 base,
            FullDataSourceV2 chunkA, FullDataSourceV2 chunkB) throws Exception {
        if (!"database".matches(System.getProperty("tasks", ".*"))) return;
        Path path = Files.createTempFile("terrain-benchmark-", ".sqlite");
        try (FullDataSourceV2Repo repo = new FullDataSourceV2Repo(AbstractDhRepo.DEFAULT_DATABASE_TYPE, path.toFile())) {
            try (FullDataSourceV2DTO initial = FullDataSourceV2DTO.CreateFromDataSource(base, CODEC)) {
                repo.save(initial);
            }
            measure("database", i -> {
                try (FullDataSourceV2DTO dto = repo.getByKey(POS);
                     FullDataSourceV2 loaded = dto.createDataSource(level, null)) {
                    if (!loaded.updateFromDataSource((i & 1) == 0 ? chunkB : chunkA))
                        throw new AssertionError("expected changed chunk in database");
                    DhLightingEngine.INSTANCE.bakeDataSourceSkyLight(loaded, 15);
                    try (FullDataSourceV2DTO saved = FullDataSourceV2DTO.CreateFromDataSource(loaded, CODEC)) {
                        repo.save(saved);
                        return saved.compressedDataByteArray.size();
                    }
                }
            }, () -> {
                try (FullDataSourceV2DTO dto = repo.getByKey(POS);
                     FullDataSourceV2 loaded = dto.createDataSource(level, null)) {
                    return digest(loaded);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        } finally {
            Files.deleteIfExists(path);
        }
    }

    public static void main(String[] args) throws Exception {
        BLOCKS[0] = new TestBlockStateWrapper("benchmark:air") {
            @Override public boolean isAir() { return true; }
            @Override public boolean isFullBlock() { return false; }
            @Override public int getOpacity() { return 0; }
        };
        for (int i = 1; i < BLOCKS.length; i++) BLOCKS[i] = new TestBlockStateWrapper("benchmark:solid" + i);
        ILevelWrapper level = bindWrappers();
        try (FullDataSourceV2 section = tile(64, 0, false);
             FullDataSourceV2 caves = overhangs();
             FullDataSourceV2 chunkA = tile(16, 0, false);
             FullDataSourceV2 chunkB = tile(16, 1, false);
             FullDataSourceV2 denseA = tile(64, 0, true);
             FullDataSourceV2 denseB = tile(64, 1, true);
             FullDataSourceV2 parent = FullDataSourceV2.createEmpty(DhSectionPos.getParentPos(POS));
             FullDataSourceV2 leaf = tile(64, 0, false);
             FullDataSourceV2DTO dto = FullDataSourceV2DTO.CreateFromDataSource(denseA, CODEC)) {
            measure("sky", i -> {
                DhLightingEngine.INSTANCE.bakeDataSourceSkyLight(section, 15);
                return section.dataPoints[i % 4096].size();
            }, () -> digest(section));
            measure("overhangs", i -> {
                DhLightingEngine.INSTANCE.bakeDataSourceSkyLight(caves, 15);
                return caves.dataPoints[i % 4096].size();
            }, () -> digest(caves));
            measure("fresh", i -> {
                try (FullDataSourceV2 empty = FullDataSourceV2.createEmpty(POS)) {
                    if (!empty.updateFromDataSource(chunkA)) throw new AssertionError("missing chunk");
                    DhLightingEngine.INSTANCE.bakeDataSourceSkyLight(empty, 15);
                    try (FullDataSourceV2DTO saved = FullDataSourceV2DTO.CreateFromDataSource(empty, CODEC)) {
                        return saved.compressedDataByteArray.size();
                    }
                }
            }, () -> {
                try (FullDataSourceV2 empty = FullDataSourceV2.createEmpty(POS)) {
                    empty.updateFromDataSource(chunkA);
                    DhLightingEngine.INSTANCE.bakeDataSourceSkyLight(empty, 15);
                    return digest(empty);
                }
            });
            measure("leaf", i -> {
                if (!leaf.updateFromDataSource((i & 1) == 0 ? chunkB : chunkA))
                    throw new AssertionError("expected changed chunk");
                DhLightingEngine.INSTANCE.bakeDataSourceSkyLight(leaf, 15);
                try (FullDataSourceV2DTO encoded = FullDataSourceV2DTO.CreateFromDataSource(leaf, CODEC);
                     FullDataSourceV2 decoded = encoded.createUnitTestDataSource()) {
                    return decoded.dataPoints[i % 4096].size() + encoded.compressedDataByteArray.size();
                }
            }, () -> digest(leaf));
            try (FullDataSourceV2 stable = FullDataSourceV2.createEmpty(POS)) {
                stable.updateFromDataSource(section);
                DhLightingEngine.INSTANCE.bakeDataSourceSkyLight(stable, 15);
                try (FullDataSourceV2DTO stored = FullDataSourceV2DTO.CreateFromDataSource(stable, CODEC)) {
                    int[] changed = {0};
                    measure("replay", i -> {
                        try (FullDataSourceV2 loaded = stored.createDataSource(level, null)) {
                            if (loaded.updateFromDataSource(stable)) {
                                changed[0]++;
                                DhLightingEngine.INSTANCE.bakeDataSourceSkyLight(loaded, 15);
                                try (FullDataSourceV2DTO saved = FullDataSourceV2DTO.CreateFromDataSource(loaded, CODEC)) {
                                    return saved.compressedDataByteArray.size();
                                }
                            }
                            return loaded.dataPoints[i % 4096].size();
                        }
                    }, () -> {
                        try (FullDataSourceV2 loaded = stored.createDataSource(level, null)) {
                            if (loaded.updateFromDataSource(stable))
                                DhLightingEngine.INSTANCE.bakeDataSourceSkyLight(loaded, 15);
                            if (digest(loaded) != digest(stable)) throw new AssertionError("replay mismatch");
                            return digest(loaded);
                        } catch (Exception ex) {
                            throw new AssertionError(ex);
                        }
                    });
                    System.out.println("REPLAY_CHANGES," + changed[0]);
                }
            }
            measure("parent", i -> {
                parent.updateFromDataSource((i & 1) == 0 ? denseA : denseB);
                return parent.dataPoints[0].size();
            }, () -> digest(parent));
            measure("encode", i -> {
                try (FullDataSourceV2DTO encoded = FullDataSourceV2DTO.CreateFromDataSource(denseA, CODEC)) {
                    return encoded.compressedDataByteArray.size();
                }
            }, () -> {
                try (FullDataSourceV2DTO saved = FullDataSourceV2DTO.CreateFromDataSource(denseA, CODEC)) {
                    if (!saved.compressedDataByteArray.equals(dto.compressedDataByteArray))
                        throw new AssertionError("unstable frame");
                    return saved.compressedDataByteArray.hashCode();
                } catch (Exception ex) {
                    throw new AssertionError(ex);
                }
            });
            measure("decode", i -> {
                try (FullDataSourceV2 decoded = dto.createUnitTestDataSource()) {
                    return decoded.dataPoints[i % 4096].size();
                }
            }, () -> {
                try (FullDataSourceV2 decoded = dto.createUnitTestDataSource()) {
                    if (digest(decoded) != digest(denseA)) throw new AssertionError("codec mismatch");
                    return digest(decoded);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
            database(level, section, chunkA, chunkB);
        }
    }
}
