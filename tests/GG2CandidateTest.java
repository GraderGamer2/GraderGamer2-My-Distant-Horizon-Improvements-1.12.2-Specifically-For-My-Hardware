package tests;

import com.github.luben.zstd.Zstd;
import com.seibel.distanthorizons.api.enums.config.EDhApiDataCompressionMode;
import com.seibel.distanthorizons.api.enums.config.EDhApiWorldCompressionMode;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;
import com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import com.seibel.distanthorizons.core.dependencyInjection.SingletonInjector;
import com.seibel.distanthorizons.core.generation.DhLightingEngine;
import com.seibel.distanthorizons.core.wrapperInterfaces.IWrapperFactory;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper;
import com.seibel.distanthorizons.core.dataObjects.render.bufferBuilding.BufferMergeDirectionEnum;
import com.seibel.distanthorizons.core.dataObjects.render.bufferBuilding.BufferQuad;
import com.seibel.distanthorizons.core.dataObjects.render.bufferBuilding.LodQuadBuilder;
import com.seibel.distanthorizons.core.file.fullDatafile.GeneratedFullDataSourceProvider;
import com.seibel.distanthorizons.core.pos.DhSectionPos;
import com.seibel.distanthorizons.core.sql.dto.FullDataSourceV2DTO;
import com.seibel.distanthorizons.core.sql.repo.AbstractDhRepo;
import com.seibel.distanthorizons.core.sql.repo.FullDataSourceV2Repo;
import com.seibel.distanthorizons.core.util.FullDataPointUtil;
import com.seibel.distanthorizons.core.util.objects.dataStreams.DhDataInputStream;
import com.seibel.distanthorizons.core.util.objects.dataStreams.DhDataOutputStream;
import com.seibel.distanthorizons.core.util.objects.pooling.PhantomArrayList.PhantomArrayListCheckout;

import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import testItems.wrappers.TestBiomeWrapper;
import testItems.wrappers.TestBlockStateWrapper;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.Random;
import java.util.concurrent.*;

public class GG2CandidateTest {

    @Rule public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void compressionRoundTrip() throws Exception {
        for (int len : new int[] {1, 127, 4096, 65536, 262144}) {
            byte[] raw = new byte[len];
            new Random(3241 + len).nextBytes(raw);
            for (EDhApiDataCompressionMode mode :
                    new EDhApiDataCompressionMode[] {
                        EDhApiDataCompressionMode.UNCOMPRESSED,
                        EDhApiDataCompressionMode.Z_STD_BLOCK
                    }) {
                ByteArrayList dst = new ByteArrayList();
                try (DhDataOutputStream stream = DhDataOutputStream.create(mode, dst)) {
                    stream.write(raw);
                }
                Assert.assertArrayEquals(
                        raw,
                        mode == EDhApiDataCompressionMode.UNCOMPRESSED
                                ? dst.toByteArray()
                                : Zstd.decompress(dst.toByteArray(), len));
            }
        }
    }

    @Test
    public void sortedTransitionBoundaries() throws Exception {
        Class<?> c =
                com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2.class;
        java.lang.reflect.Method method =
                c.getDeclaredMethod(
                        "collectYTransitions",
                        LongArrayList[].class,
                        BitSet.class,
                        IntArrayList.class);
        method.setAccessible(true);
        Random rng = new Random(349);
        for (int trial = 0; trial < 64; trial++) {
            it.unimi.dsi.fastutil.longs.LongArrayList[] columns =
                    new it.unimi.dsi.fastutil.longs.LongArrayList[4];
            java.util.TreeSet<Integer> expected = new java.util.TreeSet<>();
            for (int i = 0; i < 4; i++) {
                columns[i] = new it.unimi.dsi.fastutil.longs.LongArrayList();
                for (int j = 0; j < trial; j++) {
                    int bottom = rng.nextInt(200), height = 1 + rng.nextInt(32);
                    columns[i].add(
                            com.seibel.distanthorizons.core.util.FullDataPointUtil.encode(
                                    1, height, bottom, (byte) 0, (byte) 0));
                    expected.add(bottom);
                    expected.add(bottom + height);
                }
            }
            it.unimi.dsi.fastutil.ints.IntArrayList result =
                    (it.unimi.dsi.fastutil.ints.IntArrayList)
                            method.invoke(null, columns, new BitSet(), new IntArrayList());
            Assert.assertEquals(new java.util.ArrayList<Integer>(expected), result);
        }
    }

    @Test
    public void pooledDecodeAndVarints() throws Exception {
        int[] numbers = {0, 1, 127, 128, 255, 16383, 16384, 2097151, 2097152, Integer.MAX_VALUE};
        for (int trial = 0; trial < 10; trial++) {
            ByteArrayList dst = new ByteArrayList();
            try (DhDataOutputStream stream =
                    DhDataOutputStream.create(EDhApiDataCompressionMode.Z_STD_BLOCK, dst)) {
                for (int n : numbers)
                    com.seibel.distanthorizons.core.sql.dto.util.VarintUtil.writeVarint(stream, n);
            }
            dst.ensureCapacity(dst.size() + 512);
            try (com.seibel.distanthorizons.core.util.objects.pooling.PhantomArrayList
                                    .PhantomArrayListCheckout
                            checkout =
                                    com.seibel.distanthorizons.core.sql.dto.FullDataSourceV2DTO
                                            .ARRAY_LIST_POOL
                                            .checkoutByteArrays(1);
                    com.seibel.distanthorizons.core.util.objects.dataStreams.DhDataInputStream
                            stream =
                                    com.seibel.distanthorizons.core.util.objects.dataStreams
                                            .DhDataInputStream.create(
                                            dst, EDhApiDataCompressionMode.Z_STD_BLOCK, checkout)) {
                for (int n : numbers)
                    Assert.assertEquals(
                            n,
                            com.seibel.distanthorizons.core.sql.dto.util.VarintUtil.readVarint(
                                    stream));
                Assert.assertEquals(-1, stream.read());
            }
        }
    }

    @Test
    public void transitionScratchCanBeReusedWithoutStaleBoundaries() throws Exception {
        Class<?> c =
                com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2.class;
        java.lang.reflect.Method m =
                c.getDeclaredMethod(
                        "collectYTransitions",
                        it.unimi.dsi.fastutil.longs.LongArrayList[].class,
                        java.util.BitSet.class,
                        it.unimi.dsi.fastutil.ints.IntArrayList.class);
        m.setAccessible(true);
        java.util.BitSet bits = new java.util.BitSet();
        it.unimi.dsi.fastutil.ints.IntArrayList result =
                new it.unimi.dsi.fastutil.ints.IntArrayList();
        it.unimi.dsi.fastutil.longs.LongArrayList[] columns =
                new it.unimi.dsi.fastutil.longs.LongArrayList[4];
        columns[0] = new it.unimi.dsi.fastutil.longs.LongArrayList();
        columns[0].add(
                com.seibel.distanthorizons.core.util.FullDataPointUtil.encode(
                        1, 20, 100, (byte) 0, (byte) 0));
        Assert.assertEquals(
                java.util.Arrays.asList(100, 120), m.invoke(null, columns, bits, result));
        columns[0].clear();
        columns[0].add(
                com.seibel.distanthorizons.core.util.FullDataPointUtil.encode(
                        1, 3, 0, (byte) 0, (byte) 0));
        Assert.assertEquals(java.util.Arrays.asList(0, 3), m.invoke(null, columns, bits, result));
    }

    @Test
    public void bulkMetadataSerializationPreservesExactBytes() throws Exception {
        Class<?> dto = com.seibel.distanthorizons.core.sql.dto.FullDataSourceV2DTO.class;
        byte[] raw = new byte[4096];
        new Random(77).nextBytes(raw);
        ByteArrayList input = new ByteArrayList(raw);
        input.ensureCapacity(raw.length + 500);
        for (String method :
                new String[] {"writeGenerationStepsToBlob", "writeWorldCompressionModeToBlob"}) {
            java.lang.reflect.Method m =
                    dto.getDeclaredMethod(
                            method,
                            ByteArrayList.class,
                            ByteArrayList.class,
                            EDhApiDataCompressionMode.class);
            m.setAccessible(true);
            for (EDhApiDataCompressionMode mode :
                    new EDhApiDataCompressionMode[] {
                        EDhApiDataCompressionMode.UNCOMPRESSED,
                        EDhApiDataCompressionMode.Z_STD_BLOCK
                    }) {
                ByteArrayList output = new ByteArrayList();
                m.invoke(null, input, output, mode);
                Assert.assertArrayEquals(
                        raw,
                        mode == EDhApiDataCompressionMode.UNCOMPRESSED
                                ? output.toByteArray()
                                : Zstd.decompress(output.toByteArray(), raw.length));
            }
        }
    }

    @Test
    public void packedTerrainRoundTrip() throws Exception {
        Class<?> dto = com.seibel.distanthorizons.core.sql.dto.FullDataSourceV2DTO.class;
        Class<?> cols = it.unimi.dsi.fastutil.longs.LongArrayList[].class;
        Class<?> dir = com.seibel.distanthorizons.core.enums.EDhDirection.class;
        java.lang.reflect.Method write =
                dto.getDeclaredMethod(
                        "writeDataSourceDataArrayToBlobV2",
                        cols,
                        ByteArrayList.class,
                        dir,
                        EDhApiDataCompressionMode.class);
        java.lang.reflect.Method read =
                dto.getDeclaredMethod(
                        "readBlobToDataSourceDataArrayV2",
                        ByteArrayList.class,
                        cols,
                        dir,
                        EDhApiDataCompressionMode.class);
        write.setAccessible(true);
        read.setAccessible(true);
        int w = com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2.WIDTH;
        it.unimi.dsi.fastutil.longs.LongArrayList[]
                input = new it.unimi.dsi.fastutil.longs.LongArrayList[w * w],
                output = new it.unimi.dsi.fastutil.longs.LongArrayList[w * w];
        for (int i = 0; i < w * w; i++) {
            input[i] = new it.unimi.dsi.fastutil.longs.LongArrayList();
            output[i] = new it.unimi.dsi.fastutil.longs.LongArrayList();
            if (i % 5 == 0)
                input[i].add(
                        com.seibel.distanthorizons.core.util.FullDataPointUtil.encode(
                                1 + i % 11, 3, 11, (byte) (i % 16), (byte) (i % 16)));
        }
        for (EDhApiDataCompressionMode mode :
                new EDhApiDataCompressionMode[] {
                    EDhApiDataCompressionMode.UNCOMPRESSED, EDhApiDataCompressionMode.Z_STD_BLOCK
                }) {
            ByteArrayList encoded = new ByteArrayList();
            write.invoke(null, input, encoded, null, mode);
            read.invoke(null, encoded, output, null, mode);
            for (int x = 1; x < w - 1; x++)
                for (int z = 1; z < w - 1; z++) {
                    int i =
                            com.seibel.distanthorizons.core.dataObjects.fullData.sources
                                    .FullDataSourceV2.relativePosToIndex(x, z);
                    Assert.assertEquals(input[i], output[i]);
                }
        }
    }

    @Test
    public void fastutil821EmptyBackingArrayResize() {
        it.unimi.dsi.fastutil.longs.LongArrayList longs =
                new it.unimi.dsi.fastutil.longs.LongArrayList();
        it.unimi.dsi.fastutil.shorts.ShortArrayList shorts =
                new it.unimi.dsi.fastutil.shorts.ShortArrayList();
        it.unimi.dsi.fastutil.bytes.ByteArrayList bytes =
                new it.unimi.dsi.fastutil.bytes.ByteArrayList();
        it.unimi.dsi.fastutil.chars.CharArrayList chars =
                new it.unimi.dsi.fastutil.chars.CharArrayList();
        for (int count : new int[] {0, 1, 9, 100, 0, 2, 1000}) {
            com.seibel.distanthorizons.core.util.ListUtil.clearAndSetSize(longs, count);
            com.seibel.distanthorizons.core.util.ListUtil.clearAndSetSize(shorts, count);
            com.seibel.distanthorizons.core.util.ListUtil.clearAndSetSize(bytes, count);
            com.seibel.distanthorizons.core.util.ListUtil.clearAndSetSize(chars, count);
            Assert.assertEquals(count, longs.size());
            Assert.assertEquals(count, shorts.size());
            Assert.assertEquals(count, bytes.size());
            Assert.assertEquals(count, chars.size());
            for (int i = 0; i < count; i++) {
                Assert.assertEquals(0L, longs.getLong(i));
                Assert.assertEquals(0, shorts.getShort(i));
                Assert.assertEquals(0, bytes.getByte(i));
                Assert.assertEquals(0, chars.getChar(i));
            }
            if (count > 0) {
                longs.set(0, 7L);
                shorts.set(0, (short) 7);
                bytes.set(0, (byte) 7);
                chars.set(0, (char) 7);
            }
        }
    }

    @Test
    public void descendingColumnLookupMatchesLinearSearch() throws Exception {
        Random rng = new Random(882);
        for (int trial = 0; trial < 128; trial++) {
            it.unimi.dsi.fastutil.longs.LongArrayList column =
                    new it.unimi.dsi.fastutil.longs.LongArrayList();
            int y = 300;
            for (int i = 0; i < trial && y > 5; i++) {
                int height = 1 + rng.nextInt(5);
                y -= height;
                if (y < 0) break;
                column.add(
                        com.seibel.distanthorizons.core.util.FullDataPointUtil.encode(
                                1, height, y, (byte) 0, (byte) 0));
                y -= rng.nextInt(3);
            }
            for (int target = -1; target <= 305; target++) {
                int expected = -1;
                for (int j = 0; j < column.size(); j++)
                    if (com.seibel.distanthorizons.core.util.FullDataPointUtil.getBottomY(
                                    column.getLong(j))
                            <= target) {
                        expected = j;
                        break;
                    }
                Assert.assertEquals(
                        expected,
                        com.seibel.distanthorizons.core.util.FullDataPointUtil
                                .findFirstBottomAtOrBelow(column, target));
            }
        }
    }

    @Test
    public void compressionScratchConcurrentAndOversize() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            java.util.ArrayList<Future<?>> tasks = new java.util.ArrayList<>();
            for (int worker = 0; worker < 8; worker++) {
                final int id = worker;
                tasks.add(
                        pool.submit(
                                () -> {
                                    for (int size : new int[] {1, 4096, 65536, 600000, 131072, 7}) {
                                        byte[] raw = new byte[size];
                                        new Random(size + id).nextBytes(raw);
                                        ByteArrayList dst = new ByteArrayList();
                                        try (DhDataOutputStream stream =
                                                DhDataOutputStream.create(
                                                        EDhApiDataCompressionMode.Z_STD_BLOCK,
                                                        dst)) {
                                            stream.write(raw);
                                        }
                                        Assert.assertArrayEquals(
                                                raw, Zstd.decompress(dst.toByteArray(), size));
                                    }
                                    return null;
                                }));
            }
            for (Future<?> task : tasks) task.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void powerOfTwoQuadBoundaryMatchesFloorDivision() {
        for (int width : new int[] {16, 2048})
            for (int x = Short.MIN_VALUE; x <= Short.MAX_VALUE; x++)
                Assert.assertEquals(
                        Math.floorDiv(x, width), x >> Integer.numberOfTrailingZeros(width));
    }

    @Test
    public void updaterFacadesAreOfflineAndDoNotTouchFiles() throws Exception {
        java.nio.file.Path file = java.nio.file.Files.createTempFile("gg2-updater-test", ".jar");
        byte[] original = {1, 2, 3, 4};
        try {
            java.nio.file.Files.write(file, original);
            Assert.assertFalse(com.seibel.distanthorizons.core.jar.updater.SelfUpdater.onStart());
            Assert.assertFalse(com.seibel.distanthorizons.core.jar.updater.SelfUpdater.updateMod());
            Assert.assertFalse(
                    com.seibel.distanthorizons.core.jar.updater.SelfUpdater.updateMod(
                            "1.12.2", file.toFile()));
            Assert.assertFalse(
                    com.seibel.distanthorizons.core.jar.updater.SelfUpdater.updateStableMod(
                            "1.12.2", file.toFile()));
            Assert.assertFalse(
                    com.seibel.distanthorizons.core.jar.updater.SelfUpdater.updateNightlyMod(
                            "1.12.2", file.toFile()));
            com.seibel.distanthorizons.core.jar.updater.SelfUpdater.newFileLocation = file.toFile();
            com.seibel.distanthorizons.core.jar.updater.SelfUpdater.deleteOldJarOnJvmShutdown =
                    true;
            com.seibel.distanthorizons.core.jar.updater.SelfUpdater.onClose();
            Assert.assertArrayEquals(original, java.nio.file.Files.readAllBytes(file));
            Assert.assertFalse(com.seibel.distanthorizons.core.jar.installer.ModrinthGetter.init());
            Assert.assertNull(
                    com.seibel.distanthorizons.core.jar.installer.ModrinthGetter
                            .getLatestDownloadForVersion("1.12.2"));
            com.seibel.distanthorizons.core.jar.installer.GitlabGetter g =
                    new com.seibel.distanthorizons.core.jar.installer.GitlabGetter();
            Assert.assertTrue(g.projectPipelines.isEmpty());
            Assert.assertTrue(g.getDownloads(1).isEmpty());
            Assert.assertNull(
                    com.seibel.distanthorizons.core.jar.installer.GitlabGetter.getLatestForVersion(
                            "1.12.2"));
        } finally {
            java.nio.file.Files.deleteIfExists(file);
        }
    }

    @Test
    public void bulkBlobReadsPreserveBytesAndReuseList() throws Exception {
        java.lang.reflect.Method m =
                com.seibel.distanthorizons.core.sql.repo.FullDataSourceV2Repo.class
                        .getDeclaredMethod(
                                "putAllBytes", java.io.InputStream.class, ByteArrayList.class);
        m.setAccessible(true);
        ByteArrayList result = new ByteArrayList(16);
        for (int len : new int[] {0, 1, 8191, 8192, 8193, 65536, 3}) {
            byte[] raw = new byte[len];
            new Random(len).nextBytes(raw);
            Assert.assertSame(
                    result, m.invoke(null, new java.io.ByteArrayInputStream(raw), result));
            Assert.assertArrayEquals(raw, result.toByteArray());
        }
        Assert.assertSame(result, m.invoke(null, null, result));
        Assert.assertTrue(result.isEmpty());
    }

    @Test
    public void unchangedLightWritesPreservePackedState() {
        com.seibel.distanthorizons.core.wrapperInterfaces.chunk.ChunkLightStorage.LightSection s =
                new com.seibel
                        .distanthorizons
                        .core
                        .wrapperInterfaces
                        .chunk
                        .ChunkLightStorage
                        .LightSection(0);
        s.set(2, 3, 4, 7);
        for (int i = 0; i < 1000; i++) {
            s.set(2, 3, 4, 7);
            s.set(1, 2, 3, 0);
        }
        Assert.assertEquals(7, s.get(2, 3, 4));
        Assert.assertEquals(4095, s.counts[0]);
        Assert.assertEquals(1, s.counts[7]);
        s.set(2, 3, 4, 0);
        Assert.assertEquals(0, s.get(2, 3, 4));
        Assert.assertNull(s.data);
        Assert.assertEquals(4096, s.counts[0]);
    }

    @Test
    public void pooledStringsPreserveSubstringsAndIdentity() throws Exception {
        com.seibel.distanthorizons.core.util.objects.pooling.StringPool pool =
                com.seibel.distanthorizons.core.util.objects.pooling.StringPool.INSTANCE;
        it.unimi.dsi.fastutil.chars.CharArrayList a =
                new it.unimi.dsi.fastutil.chars.CharArrayList("prefix:stone:suffix".toCharArray());
        String expected = pool.getPooledString(a, 7, 5);
        Assert.assertEquals("stone", expected);
        ExecutorService e = Executors.newFixedThreadPool(4);
        try {
            java.util.ArrayList<Future<String>> tasks = new java.util.ArrayList<>();
            for (int i = 0; i < 40; i++)
                tasks.add(
                        e.submit(
                                () ->
                                        pool.getPooledString(
                                                new it.unimi.dsi.fastutil.chars.CharArrayList(
                                                        "stone".toCharArray()))));
            for (Future<String> f : tasks) Assert.assertSame(expected, f.get(10, TimeUnit.SECONDS));
        } finally {
            e.shutdownNow();
        }
    }

    @Test
    public void renderColumnCopyWithDifferentStride() {
        it.unimi.dsi.fastutil.longs.LongArrayList
                from =
                        new it.unimi.dsi.fastutil.longs.LongArrayList(
                                new long[] {99, 1, 2, 3, 4, 99}),
                to =
                        new it.unimi.dsi.fastutil.longs.LongArrayList(
                                new long[] {99, 9, 9, 9, 9, 9, 9, 99});
        it.unimi.dsi.fastutil.longs.LongArrayList v =
                new it.unimi.dsi.fastutil.longs.LongArrayList(new long[] {7, 8});
        try (com.seibel.distanthorizons.core.dataObjects.render.columnViews.ColumnRenderView src =
                        com.seibel.distanthorizons.core.dataObjects.render.columnViews
                                .ColumnRenderView.getPooled(from, v, 4, 1, 0, 2);
                com.seibel.distanthorizons.core.dataObjects.render.columnViews.ColumnRenderView
                        dst =
                                com.seibel.distanthorizons.core.dataObjects.render.columnViews
                                        .ColumnRenderView.getPooled(to, v, 6, 1, 0, 3)) {
            dst.changeVerticalSizeFrom(src, null, x -> false);
            Assert.assertArrayEquals(new long[] {99, 1, 2, 0, 3, 4, 0, 99}, to.toLongArray());
        }
    }

    @Test
    public void lightingStackGrowsAndReusesWithoutChangingLifo() throws Exception {
        Class<?> c =
                Class.forName(
                        "com.seibel.distanthorizons.core.generation.DhLightingEngine$StableLightPosStack");
        Class<?> posClass =
                Class.forName(
                        "com.seibel.distanthorizons.core.generation.DhLightingEngine$LightPos");
        java.lang.reflect.Constructor<?> ctor = c.getDeclaredConstructor();
        ctor.setAccessible(true);
        Object stack = ctor.newInstance();
        java.lang.reflect.Constructor<?> posCtor =
                posClass.getDeclaredConstructor(int.class, int.class, int.class, int.class);
        posCtor.setAccessible(true);
        Object pos = posCtor.newInstance(0, 0, 0, 0);
        java.lang.reflect.Method
                push = c.getDeclaredMethod("push", int.class, int.class, int.class, int.class),
                pop = c.getDeclaredMethod("popMutate", posClass, int.class),
                empty = c.getDeclaredMethod("isLightLevelEmpty", int.class);
        push.setAccessible(true);
        pop.setAccessible(true);
        empty.setAccessible(true);
        com.seibel.distanthorizons.core.pos.blockPos.DhBlockPosMutable actual =
                (com.seibel.distanthorizons.core.pos.blockPos.DhBlockPosMutable) pos;
        for (int pass = 0; pass < 2; pass++)
            for (int level : new int[] {1, 15}) {
                for (int i = 0; i < 10000; i++) push.invoke(stack, i, -i, i + 17, level);
                for (int i = 9999; i >= 0; i--) {
                    pop.invoke(stack, pos, level);
                    Assert.assertEquals(i, actual.getX());
                    Assert.assertEquals(-i, actual.getY());
                    Assert.assertEquals(i + 17, actual.getZ());
                }
                Assert.assertEquals(Boolean.TRUE, empty.invoke(stack, level));
            }
    }

    @Test
    public void fusedLightAveragesMatchPreviousImplementation() throws Exception {
        Class<?> c =
                com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2.class;
        Method average =
                c.getDeclaredMethod(
                        "averageLightsForWinningId",
                        int[].class,
                        int[].class,
                        int[].class,
                        int.class);
        average.setAccessible(true);
        Random random = new Random(409);
        for (int i = 0; i < 10000; i++) {
            int[] blockLight = new int[4];
            int[] skyLight = new int[4];
            int[] ids = new int[4];
            for (int j = 0; j < 4; j++) {
                blockLight[j] = random.nextInt(16);
                skyLight[j] = random.nextInt(16);
                ids[j] = random.nextInt(4);
            }
            int id = random.nextInt(5);
            int actual = (Integer) average.invoke(null, blockLight, skyLight, ids, id);
            Assert.assertEquals(referenceLightAverage(blockLight, ids, id), actual >>> 8);
            Assert.assertEquals(referenceLightAverage(skyLight, ids, id), actual & 255);
        }
    }

    private static int referenceLightAverage(int[] light, int[] ids, int winningId) {
        int sum = 0;
        int matchingSum = 0;
        int matches = 0;
        for (int i = 0; i < ids.length; i++) {
            sum += light[i];
            if (ids[i] == winningId) {
                matchingSum += light[i];
                matches++;
            }
        }
        return matches == 0 ? sum / ids.length : matchingSum / matches;
    }

    @Test
    public void packedColumnComparisonIgnoresUnusedCapacity() throws Exception {
        Class<?> c =
                com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2.class;
        Class<?> list = it.unimi.dsi.fastutil.longs.LongArrayList.class;
        java.lang.reflect.Method m = c.getDeclaredMethod("samePackedColumns", list, list);
        m.setAccessible(true);
        it.unimi.dsi.fastutil.longs.LongArrayList
                a = new it.unimi.dsi.fastutil.longs.LongArrayList(new long[] {1, 2, 3}),
                b = new it.unimi.dsi.fastutil.longs.LongArrayList(new long[] {1, 2, 3});
        b.ensureCapacity(128);
        b.elements()[99] = 123;
        Assert.assertEquals(Boolean.TRUE, m.invoke(null, a, b));
        b.set(1, 8);
        Assert.assertEquals(Boolean.FALSE, m.invoke(null, a, b));
        b.clear();
        Assert.assertEquals(Boolean.FALSE, m.invoke(null, a, b));
    }

    @Test
    public void mappingBytesAndSeparatorPreserveOriginalFormat() throws Exception {
        Class<?> c = com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap.class;
        java.lang.reflect.Method
                widen =
                        c.getDeclaredMethod(
                                "widenMappingBytes", byte[].class, char[].class, int.class),
                find =
                        c.getDeclaredMethod(
                                "findSeparatorStart",
                                it.unimi.dsi.fastutil.chars.CharArrayList.class);
        widen.setAccessible(true);
        find.setAccessible(true);
        byte[] raw = new byte[256];
        char[] chars = new char[260];
        for (int i = 0; i < 256; i++) raw[i] = (byte) i;
        chars[256] = 'Q';
        widen.invoke(null, raw, chars, 256);
        for (int i = 0; i < 256; i++) Assert.assertEquals(i, chars[i]);
        Assert.assertEquals('Q', chars[256]);
        String biome = "minecraft:plains",
                block = "minecraft:stone",
                serial = biome + "_DH-BSW_" + block;
        it.unimi.dsi.fastutil.chars.CharArrayList data =
                new it.unimi.dsi.fastutil.chars.CharArrayList(serial.toCharArray());
        int sep = (Integer) find.invoke(null, data);
        Assert.assertEquals(biome.length(), sep);
        com.seibel.distanthorizons.core.util.objects.pooling.StringPool pool =
                com.seibel.distanthorizons.core.util.objects.pooling.StringPool.INSTANCE;
        Assert.assertEquals(biome, pool.getPooledString(data, 0, sep));
        Assert.assertEquals(block, pool.getPooledString(data, sep + 8, block.length()));
    }

    @Test
    public void packedLightByteMatchesBothFields() {
        for (int b = 0; b < 16; b++)
            for (int s = 0; s < 16; s++) {
                long value =
                        ((long) b
                                        << com.seibel.distanthorizons.core.util.FullDataPointUtil
                                                .BLOCK_LIGHT_OFFSET)
                                | ((long) s
                                        << com.seibel.distanthorizons.core.util.FullDataPointUtil
                                                .SKY_LIGHT_OFFSET);
                Assert.assertEquals(
                        (b << 4) | s,
                        com.seibel.distanthorizons.core.util.FullDataPointUtil.getPackedLight(
                                value));
            }
    }

    @Test
    public void pooledCompressionSourceHasIndependentOwnership() throws Exception {
        byte[] a = new byte[10000], b = new byte[20000];
        new Random(84).nextBytes(a);
        new Random(99).nextBytes(b);
        ByteArrayList aOut = new ByteArrayList(), bOut = new ByteArrayList();
        DhDataOutputStream first =
                DhDataOutputStream.create(EDhApiDataCompressionMode.Z_STD_BLOCK, aOut);
        DhDataOutputStream second =
                DhDataOutputStream.create(EDhApiDataCompressionMode.Z_STD_BLOCK, bOut);
        first.write(a, 0, 5000);
        second.write(b);
        second.close();
        first.write(a, 5000, 5000);
        first.close();
        byte[] frame = aOut.toByteArray();
        first.close();
        Assert.assertArrayEquals(frame, aOut.toByteArray());
        Assert.assertArrayEquals(a, Zstd.decompress(frame, a.length));
        Assert.assertArrayEquals(b, Zstd.decompress(bOut.toByteArray(), b.length));
        ByteArrayList cOut = new ByteArrayList();
        try (DhDataOutputStream c =
                DhDataOutputStream.create(EDhApiDataCompressionMode.Z_STD_BLOCK, cOut)) {
            c.write(b);
        }
        Assert.assertArrayEquals(b, Zstd.decompress(cOut.toByteArray(), b.length));
        Assert.assertArrayEquals(frame, aOut.toByteArray());
    }

    @Test
    public void cachedAirClassificationPreservesCollisionAndMapping() throws Exception {
        Class<?> c =
                Class.forName(
                        "com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2$MergeScratch");
        java.lang.reflect.Constructor<?> ctor = c.getDeclaredConstructor();
        ctor.setAccessible(true);
        Object scratch = ctor.newInstance();
        java.lang.reflect.Field keys = c.getDeclaredField("airKeys"),
                values = c.getDeclaredField("airValues");
        keys.setAccessible(true);
        values.setAccessible(true);
        Assert.assertEquals(64, ((int[]) keys.get(scratch)).length);
        Assert.assertEquals(64, ((byte[]) values.get(scratch)).length);
        for (byte v : (byte[]) values.get(scratch)) Assert.assertEquals(0, v);
    }

    @Test
    public void adjacentMaskMatchesOriginalSetIncludingWraparound() throws Exception {
        Class<?> c = com.seibel.distanthorizons.core.generation.DhLightingEngine.class;
        Class<?> pos = com.seibel.distanthorizons.core.pos.DhChunkPos.class;
        java.lang.reflect.Method m = c.getDeclaredMethod("adjacentPositionBit", pos, pos);
        m.setAccessible(true);
        for (int x : new int[] {0, -88, Integer.MAX_VALUE, Integer.MIN_VALUE})
            for (int z : new int[] {0, 34, Integer.MAX_VALUE}) {
                com.seibel.distanthorizons.core.pos.DhChunkPos center =
                        new com.seibel.distanthorizons.core.pos.DhChunkPos(x, z);
                java.util.HashSet<com.seibel.distanthorizons.core.pos.DhChunkPos> expected =
                        new java.util.HashSet<>();
                for (int dx = -1; dx <= 1; dx++)
                    for (int dz = -1; dz <= 1; dz++)
                        expected.add(
                                new com.seibel.distanthorizons.core.pos.DhChunkPos(x + dx, z + dz));
                int mask = 511;
                for (int pass = 0; pass < 2; pass++)
                    for (int dx = -2; dx <= 2; dx++)
                        for (int dz = -2; dz <= 2; dz++) {
                            com.seibel.distanthorizons.core.pos.DhChunkPos candidate =
                                    new com.seibel.distanthorizons.core.pos.DhChunkPos(
                                            x + dx, z + dz);
                            int bit = (Integer) m.invoke(null, center, candidate);
                            Assert.assertEquals(expected.remove(candidate), (mask & bit) != 0);
                            mask &= ~bit;
                        }
                Assert.assertEquals(0, mask);
            }
    }

    @Test
    public void airClassificationCacheHandlesCollisions() throws Exception {
        Class<?> c =
                Class.forName(
                        "com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2$MergeScratch");
        java.lang.reflect.Constructor<?> ctor = c.getDeclaredConstructor();
        ctor.setAccessible(true);
        Object scratch = ctor.newInstance();
        Class<?> wrapper =
                com.seibel.distanthorizons.core.wrapperInterfaces.block.IBlockStateWrapper.class;
        final int[] calls = {0};
        com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap mapping =
                new com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap(0L) {
                    @Override
                    public com.seibel
                                    .distanthorizons
                                    .core
                                    .wrapperInterfaces
                                    .block
                                    .IBlockStateWrapper
                            getBlockStateWrapper(int id) {
                        calls[0]++;
                        return (com.seibel
                                        .distanthorizons
                                        .core
                                        .wrapperInterfaces
                                        .block
                                        .IBlockStateWrapper)
                                java.lang.reflect.Proxy.newProxyInstance(
                                        wrapper.getClassLoader(),
                                        new Class[] {wrapper},
                                        (proxy, method, args) -> {
                                            if (method.getName().equals("isAir")) return id == 0;
                                            throw new AssertionError(method.getName());
                                        });
                    }
                };
        java.lang.reflect.Method m =
                c.getDeclaredMethod(
                        "isAir",
                        com.seibel
                                .distanthorizons
                                .core
                                .dataObjects
                                .fullData
                                .FullDataPointIdMap
                                .class,
                        int.class);
        m.setAccessible(true);
        Assert.assertEquals(true, m.invoke(scratch, mapping, 0));
        Assert.assertEquals(true, m.invoke(scratch, mapping, 0));
        Assert.assertEquals(1, calls[0]);
        Assert.assertEquals(false, m.invoke(scratch, mapping, 64));
        Assert.assertEquals(2, calls[0]);
        Assert.assertEquals(true, m.invoke(scratch, mapping, 0));
        Assert.assertEquals(3, calls[0]);
    }

    @Test
    public void importPaletteCacheMatchesUncachedIdsAcrossCollisions() {
        Class<?> bc = com.seibel.distanthorizons.core.wrapperInterfaces.world.IBiomeWrapper.class;
        Class<?> sc =
                com.seibel.distanthorizons.core.wrapperInterfaces.block.IBlockStateWrapper.class;
        com.seibel.distanthorizons.core.wrapperInterfaces.world.IBiomeWrapper[] biomes =
                new com.seibel.distanthorizons.core.wrapperInterfaces.world.IBiomeWrapper[9];
        com.seibel.distanthorizons.core.wrapperInterfaces.block.IBlockStateWrapper[] blocks =
                new com.seibel.distanthorizons.core.wrapperInterfaces.block.IBlockStateWrapper[17];
        for (int i = 0; i < biomes.length; i++) {
            final String key = "biome" + i;
            biomes[i] =
                    (com.seibel.distanthorizons.core.wrapperInterfaces.world.IBiomeWrapper)
                            java.lang.reflect.Proxy.newProxyInstance(
                                    bc.getClassLoader(),
                                    new Class[] {bc},
                                    (o, m, a) -> {
                                        switch (m.getName()) {
                                            case "hashCode":
                                                return key.hashCode();
                                            case "equals":
                                                return o == a[0];
                                            case "getSerialString":
                                                return key;
                                            default:
                                                throw new AssertionError(m.getName());
                                        }
                                    });
        }
        for (int i = 0; i < blocks.length; i++) {
            final String key = "block" + i;
            blocks[i] =
                    (com.seibel.distanthorizons.core.wrapperInterfaces.block.IBlockStateWrapper)
                            java.lang.reflect.Proxy.newProxyInstance(
                                    sc.getClassLoader(),
                                    new Class[] {sc},
                                    (o, m, a) -> {
                                        switch (m.getName()) {
                                            case "hashCode":
                                                return key.hashCode();
                                            case "equals":
                                                return o == a[0];
                                            case "getSerialString":
                                                return key;
                                            default:
                                                throw new AssertionError(m.getName());
                                        }
                                    });
        }
        com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap
                a = new com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap(0),
                b = new com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap(0);
        com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap.ImportLookup cache =
                new com.seibel
                        .distanthorizons
                        .core
                        .dataObjects
                        .fullData
                        .FullDataPointIdMap
                        .ImportLookup(b);
        Random random = new Random(1501);
        for (int i = 0; i < 10000; i++) {
            int x = random.nextInt(biomes.length), y = random.nextInt(blocks.length);
            Assert.assertEquals(
                    a.addIfNotPresentAndGetId(biomes[x], blocks[y]),
                    cache.resolve(biomes[x], blocks[y]));
            Assert.assertEquals(a.size(), b.size());
        }
        b.clear(0);
        com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap.ImportLookup fresh =
                new com.seibel
                        .distanthorizons
                        .core
                        .dataObjects
                        .fullData
                        .FullDataPointIdMap
                        .ImportLookup(b);
        Assert.assertEquals(0, fresh.resolve(biomes[8], blocks[16]));
    }

    @Test
    public void directBlobCopyPreservesOwnershipAndNullSemantics() throws Exception {
        java.lang.reflect.Method m =
                com.seibel.distanthorizons.core.sql.repo.FullDataSourceV2Repo.class
                        .getDeclaredMethod("copyBlob", byte[].class, ByteArrayList.class);
        m.setAccessible(true);
        ByteArrayList list = new ByteArrayList(16);
        for (int length : new int[] {0, 1, 8191, 8192, 8193, 131072, 3}) {
            byte[] raw = new byte[length];
            new Random(length).nextBytes(raw);
            Assert.assertSame(list, m.invoke(null, raw, list));
            Assert.assertArrayEquals(raw, list.toByteArray());
            if (length > 0) {
                byte previous = list.getByte(0);
                raw[0] ^= 1;
                Assert.assertEquals(previous, list.getByte(0));
            }
        }
        Assert.assertSame(list, m.invoke(null, null, list));
        Assert.assertTrue(list.isEmpty());
        Assert.assertTrue(((ByteArrayList) m.invoke(null, null, null)).isEmpty());
    }

    @Test
    public void lightResetRestoresCountsAndUniformStorage() {
        com.seibel.distanthorizons.core.wrapperInterfaces.chunk.ChunkLightStorage s =
                com.seibel.distanthorizons.core.wrapperInterfaces.chunk.ChunkLightStorage
                        .createBlockLightStorage(0, 32);
        for (int pass = 0; pass < 4; pass++) {
            s.set(1, 2, 3, 7);
            s.set(2, 18, 3, 15);
            s.clear();
            for (int i = 0; i < 2; i++) {
                Assert.assertEquals(4096, s.lightSections[i].counts[0]);
                Assert.assertNull(s.lightSections[i].data);
                for (int j = 1; j < 16; j++) Assert.assertEquals(0, s.lightSections[i].counts[j]);
            }
            Assert.assertEquals(0, s.get(1, 2, 3));
            Assert.assertEquals(0, s.get(2, 18, 3));
            s.set(1, 2, 3, 9);
            s.set(1, 2, 3, 0);
            Assert.assertNull(s.lightSections[0].data);
        }
    }

    @Test
    public void reducerComparatorPreservesPackedKeysAndTies() throws Exception {
        Class<?> c = com.seibel.distanthorizons.core.util.RenderDataPointReducingList.class;
        com.seibel.distanthorizons.core.util.RenderDataPointReducingList reducer =
                new com.seibel.distanthorizons.core.util.RenderDataPointReducingList();
        java.lang.reflect.Field data = c.getDeclaredField("data"),
                sorting = c.getDeclaredField("sortingArray");
        data.setAccessible(true);
        sorting.setAccessible(true);
        java.lang.reflect.Method
                bySize = c.getDeclaredMethod("sortBySizeComparator", int.class, int.class),
                byPos = c.getDeclaredMethod("sortByPositionComparator", int.class, int.class);
        bySize.setAccessible(true);
        byPos.setAccessible(true);
        it.unimi.dsi.fastutil.longs.LongArrayList values =
                new it.unimi.dsi.fastutil.longs.LongArrayList();
        it.unimi.dsi.fastutil.shorts.ShortArrayList order =
                new it.unimi.dsi.fastutil.shorts.ShortArrayList();
        Random random = new Random(1502);
        for (int i = 0; i < 96; i++) {
            int y = random.nextInt(20);
            values.add(
                    com.seibel.distanthorizons.core.util.RenderDataPointUtil.createDataPoint(
                            0, 0, 0, 0, y + 1 + random.nextInt(10), y, 0, 0, 0));
            order.add((short) (95 - i));
        }
        data.set(reducer, values);
        sorting.set(reducer, order);
        for (int i = 0; i < 96; i++)
            for (int j = 0; j < 96; j++) {
                int a = reducer.getSortingIndex(i), b = reducer.getSortingIndex(j);
                Assert.assertEquals(
                        Integer.compare(reducer.getSize(a), reducer.getSize(b)),
                        bySize.invoke(reducer, i, j));
                Assert.assertEquals(
                        Integer.compare(reducer.getMinY(a), reducer.getMinY(b)),
                        byPos.invoke(reducer, i, j));
            }
    }

    @Test
    public void sameDetailUpdateComparesBlocksInRecipientPalette() throws Exception {
        long position = DhSectionPos.encode(DhSectionPos.SECTION_MINIMUM_DETAIL_LEVEL, 0, 0);
        try (FullDataSourceV2 target = FullDataSourceV2.createEmpty(position);
                FullDataSourceV2 changed = FullDataSourceV2.createEmpty(position);
                FullDataSourceV2 reordered = FullDataSourceV2.createEmpty(position)) {
            setTerrain(target, 0, 0, "stone", EDhApiWorldGenerationStep.FEATURES);
            setTerrain(changed, 0, 0, "dirt", EDhApiWorldGenerationStep.FEATURES);

            Assert.assertEquals(target.getColumnAtRelPos(0, 0), changed.getColumnAtRelPos(0, 0));
            Assert.assertTrue(target.updateFromDataSource(changed));
            Assert.assertEquals("dirt", getTerrainName(target, 0, 0));

            // Dirt has ID 1 in the donor and ID 0 in the compacted recipient.
            setTerrain(reordered, 1, 0, "stone", EDhApiWorldGenerationStep.EMPTY);
            setTerrain(reordered, 0, 0, "dirt", EDhApiWorldGenerationStep.FEATURES);
            Assert.assertFalse(target.updateFromDataSource(reordered));
            setTerrain(reordered, 0, 0, "dirt", EDhApiWorldGenerationStep.LIGHT);
            Assert.assertTrue(target.updateFromDataSource(reordered));
        }
    }

    @Test
    public void parentUpdateRecognizesReplacedPaletteEntries() throws Exception {
        byte detail = (byte) (DhSectionPos.SECTION_MINIMUM_DETAIL_LEVEL + 1);
        long parentPos = DhSectionPos.encode(detail, -1, 2);
        long childPos = DhSectionPos.getChildByIndex(parentPos, 0);
        try (FullDataSourceV2 parent = FullDataSourceV2.createEmpty(parentPos);
                FullDataSourceV2 stoneChild = FullDataSourceV2.createEmpty(childPos);
                FullDataSourceV2 dirtChild = FullDataSourceV2.createEmpty(childPos)) {
            for (int x = 0; x < 2; x++) {
                for (int z = 0; z < 2; z++) {
                    setTerrain(stoneChild, x, z, "stone", EDhApiWorldGenerationStep.FEATURES);
                    setTerrain(dirtChild, x, z, "dirt", EDhApiWorldGenerationStep.FEATURES);
                }
            }
            Assert.assertTrue(parent.updateFromDataSource(stoneChild));
            Assert.assertTrue(parent.updateFromDataSource(dirtChild));
            Assert.assertEquals("dirt", getTerrainName(parent, 0, 0));
            Assert.assertFalse(parent.updateFromDataSource(dirtChild));
        }
    }

    @Test
    public void parentFillPreservesGeneratedColumnsAndEmptyPlaceholders() throws Exception {
        byte detail = (byte) (DhSectionPos.SECTION_MINIMUM_DETAIL_LEVEL + 1);
        long parentPos = DhSectionPos.encode(detail, -1, 2);
        long childPos = DhSectionPos.getChildByIndex(parentPos, 0);
        try (FullDataSourceV2 parent = FullDataSourceV2.createEmpty(parentPos);
                FullDataSourceV2 child = FullDataSourceV2.createEmpty(childPos)) {
            setTerrain(parent, 0, 0, "dirt", EDhApiWorldGenerationStep.FEATURES);
            setTerrain(child, 0, 0, "stone", EDhApiWorldGenerationStep.LIGHT);
            child.setSingleColumn(
                    new LongArrayList(new long[] {FullDataPointUtil.EMPTY_DATA_POINT}),
                    4,
                    4,
                    EDhApiWorldGenerationStep.EMPTY,
                    EDhApiWorldCompressionMode.MERGE_SAME_BLOCKS);
            int filled = FullDataSourceV2.relativePosToIndex(0, 1);
            int absent = FullDataSourceV2.relativePosToIndex(4, 4);
            Assert.assertTrue(child.updateFromDataSource(parent));
            Assert.assertEquals("stone", getTerrainName(child, 0, 0));
            Assert.assertEquals("dirt", getTerrainName(child, 0, 1));
            Assert.assertEquals(
                    EDhApiWorldGenerationStep.LIGHT.value, child.columnGenerationSteps.getByte(0));
            Assert.assertEquals(
                    EDhApiWorldGenerationStep.DOWN_SAMPLED.value,
                    child.columnGenerationSteps.getByte(filled));
            Assert.assertEquals(
                    EDhApiWorldGenerationStep.EMPTY.value,
                    child.columnGenerationSteps.getByte(absent));
            Assert.assertEquals(
                    FullDataPointUtil.EMPTY_DATA_POINT, child.getColumnAtRelPos(4, 4).getLong(0));
            Assert.assertFalse(child.updateFromDataSource(parent));
        }
    }

    @Test
    public void paletteRemappingKeepsTheEmptyDataPoint() {
        Assert.assertEquals(
                FullDataPointUtil.EMPTY_DATA_POINT,
                FullDataPointUtil.remap(new int[] {5}, FullDataPointUtil.EMPTY_DATA_POINT));
    }

    @Test
    public void quadSortingPreservesEqualKeyOrder() throws Exception {
        Constructor<LodQuadBuilder> constructor = LodQuadBuilder.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        Method sort =
                LodQuadBuilder.class.getDeclaredMethod(
                        "sortQuads", ArrayList.class, BufferMergeDirectionEnum.class);
        sort.setAccessible(true);

        try (LodQuadBuilder builder = constructor.newInstance()) {
            for (int count : new int[] {1, 12, 42}) {
                ArrayList<BufferQuad> quads = new ArrayList<>();
                for (int i = 0; i < count; i++) {
                    BufferQuad quad = new BufferQuad();
                    quad.sortKeyEastWest = i < 6 ? i / 2 : (i * 11) % 4;
                    quad.sortKeyNorthSouth = (i * 3) % 5;
                    quads.add(quad);
                }
                for (BufferMergeDirectionEnum direction : BufferMergeDirectionEnum.values()) {
                    ArrayList<BufferQuad> actual = new ArrayList<>(quads);
                    ArrayList<BufferQuad> expected = new ArrayList<>(quads);
                    expected.sort(
                            Comparator.comparingLong(
                                    quad ->
                                            direction == BufferMergeDirectionEnum.EastWest
                                                    ? quad.sortKeyEastWest
                                                    : quad.sortKeyNorthSouth));
                    sort.invoke(builder, actual, direction);
                    Assert.assertEquals(expected, actual);
                }
            }
        }
    }

    @Test
    public void packedByteStreamsPreserveGrowthAndCursorSemantics() throws Exception {
        for (EDhApiDataCompressionMode mode :
                new EDhApiDataCompressionMode[] {
                    EDhApiDataCompressionMode.UNCOMPRESSED, EDhApiDataCompressionMode.Z_STD_BLOCK
                }) {
            byte[] raw = new byte[8203];
            new Random(7814).nextBytes(raw);
            ByteArrayList encoded = new ByteArrayList();
            try (DhDataOutputStream stream = DhDataOutputStream.create(mode, encoded)) {
                for (byte value : raw) {
                    stream.writeByte(value);
                }
            }

            encoded.ensureCapacity(encoded.size() + 37);
            try (PhantomArrayListCheckout checkout =
                            FullDataSourceV2DTO.ARRAY_LIST_POOL.checkoutByteArrays(1);
                    DhDataInputStream stream = DhDataInputStream.create(encoded, mode, checkout)) {
                Assert.assertEquals(raw[0] & 255, stream.readUnsignedByte());
                stream.mark(raw.length);
                Assert.assertEquals(raw[1] & 255, stream.readUnsignedByte());
                Assert.assertEquals(5, stream.skipBytes(5));
                Assert.assertEquals(raw[7] & 255, stream.readUnsignedByte());

                stream.reset();
                byte[] tail = new byte[raw.length - 1];
                stream.readFully(tail);
                Assert.assertArrayEquals(Arrays.copyOfRange(raw, 1, raw.length), tail);
                Assert.assertEquals(-1, stream.read());
            }
        }
    }

    @Test
    public void parentMergeDoesNotReuseAnInstalledColumn() throws Exception {
        byte detail = (byte) (DhSectionPos.SECTION_MINIMUM_DETAIL_LEVEL + 1);
        long parentPos = DhSectionPos.encode(detail, -3, 2);
        long childPos = DhSectionPos.getChildByIndex(parentPos, 0);
        try (FullDataSourceV2 parent = FullDataSourceV2.createEmpty(parentPos);
                FullDataSourceV2 child = FullDataSourceV2.createEmpty(childPos)) {
            writeSquare(child, 0, "stone");
            writeSquare(child, 2, "dirt");
            Assert.assertTrue(parent.updateFromDataSource(child));
            LongArrayList first = parent.getColumnAtRelPos(0, 0);
            LongArrayList second = parent.getColumnAtRelPos(1, 0);
            Assert.assertNotSame(first, second);

            Assert.assertFalse(parent.updateFromDataSource(child));
            Assert.assertSame(first, parent.getColumnAtRelPos(0, 0));
            Assert.assertSame(second, parent.getColumnAtRelPos(1, 0));

            writeSquare(child, 2, "grass");
            Assert.assertTrue(parent.updateFromDataSource(child));
            Assert.assertSame(first, parent.getColumnAtRelPos(0, 0));
            Assert.assertEquals("stone", getTerrainName(parent, 0, 0));
            Assert.assertEquals("grass", getTerrainName(parent, 1, 0));
        }
    }

    private static void writeSquare(FullDataSourceV2 child, int startX, String block)
            throws Exception {
        for (int x = startX; x < startX + 2; x++) {
            for (int z = 0; z < 2; z++) {
                setTerrain(child, x, z, block, EDhApiWorldGenerationStep.FEATURES);
            }
        }
    }

    @Test
    public void compactionPreservesFirstSeenOrderAndRemovesUnusedIds() throws Exception {
        long pos = DhSectionPos.encode(DhSectionPos.SECTION_MINIMUM_DETAIL_LEVEL, 3, -1);
        try (FullDataSourceV2 target = FullDataSourceV2.createEmpty(pos);
                FullDataSourceV2 source = FullDataSourceV2.createEmpty(pos)) {
            setTerrain(target, 2, 0, "stone", EDhApiWorldGenerationStep.FEATURES);
            setTerrain(target, 0, 0, "dirt", EDhApiWorldGenerationStep.FEATURES);
            target.mapping.addIfNotPresentAndGetId(
                    new TestBiomeWrapper("plains"), new TestBlockStateWrapper("unused"));

            setTerrain(source, 0, 0, "dirt", EDhApiWorldGenerationStep.FEATURES);
            Assert.assertFalse(target.updateFromDataSource(source));
            Assert.assertEquals(2, target.mapping.size());
            Assert.assertEquals(
                    0, FullDataPointUtil.getId(target.getColumnAtRelPos(0, 0).getLong(0)));
            Assert.assertEquals("dirt", getTerrainName(target, 0, 0));
            Assert.assertEquals("stone", getTerrainName(target, 2, 0));
        }
    }

    @Test
    public void generationMetadataReadsDistinguishMissingRowsAndConvertLegacySteps()
            throws Exception {
        byte level = DhSectionPos.SECTION_MINIMUM_DETAIL_LEVEL;
        long rawPos = DhSectionPos.encode(level, -7, 3);
        long compressedPos = DhSectionPos.encode(level, -7, 4);
        long missingPos = DhSectionPos.encode(level, -7, 5);
        ByteArrayList steps = new ByteArrayList(new byte[] {99});
        try (FullDataSourceV2Repo repo =
                new FullDataSourceV2Repo(
                        AbstractDhRepo.DEFAULT_DATABASE_TYPE,
                        temporaryFolder.newFile("metadata.sqlite"))) {
            writeGenerationSteps(
                    repo,
                    rawPos,
                    EDhApiWorldGenerationStep.LIGHT,
                    EDhApiDataCompressionMode.UNCOMPRESSED,
                    false);
            writeGenerationSteps(
                    repo,
                    compressedPos,
                    EDhApiWorldGenerationStep.FEATURES,
                    EDhApiDataCompressionMode.Z_STD_BLOCK,
                    true);

            Assert.assertFalse(repo.readColumnGenerationSteps(missingPos, steps));
            Assert.assertArrayEquals(new byte[] {99}, steps.toByteArray());

            repo.getColumnGenerationStepForPos(rawPos, steps);
            Assert.assertEquals(FullDataSourceV2.WIDTH * FullDataSourceV2.WIDTH, steps.size());
            Assert.assertEquals(
                    EDhApiWorldGenerationStep.LIGHT.value, steps.getByte(steps.size() - 1));

            Assert.assertTrue(repo.readColumnGenerationSteps(compressedPos, steps));
            Assert.assertEquals(FullDataSourceV2.WIDTH * FullDataSourceV2.WIDTH, steps.size());
            for (int i = 0; i < steps.size(); i++) {
                Assert.assertEquals(EDhApiWorldGenerationStep.SURFACE.value, steps.getByte(i));
            }
        }
    }

    @Test
    public void generationSelectionReadsEachSectionOnceAndPreservesOrder() throws Exception {
        byte leaf = DhSectionPos.SECTION_MINIMUM_DETAIL_LEVEL;
        long parent = DhSectionPos.encode((byte) (leaf + 1), -4, 8);
        long missing = DhSectionPos.getChildByIndex(parent, 0);
        long complete = DhSectionPos.getChildByIndex(parent, 1);
        long partial = DhSectionPos.getChildByIndex(parent, 2);
        long detailed = DhSectionPos.getChildByIndex(parent, 3);

        Method find =
                GeneratedFullDataSourceProvider.class.getDeclaredMethod(
                        "findMissingSections",
                        FullDataSourceV2Repo.class,
                        long.class,
                        byte.class,
                        byte.class);
        find.setAccessible(true);

        try (MetadataCountingRepo repo =
                new MetadataCountingRepo(temporaryFolder.newFile("requests.sqlite"))) {
            writeGenerationSteps(
                    repo,
                    parent,
                    EDhApiWorldGenerationStep.FEATURES,
                    EDhApiDataCompressionMode.Z_STD_BLOCK,
                    false);
            writeGenerationSteps(
                    repo,
                    complete,
                    EDhApiWorldGenerationStep.FEATURES,
                    EDhApiDataCompressionMode.UNCOMPRESSED,
                    false);
            writeGenerationSteps(
                    repo,
                    partial,
                    EDhApiWorldGenerationStep.SURFACE,
                    EDhApiDataCompressionMode.Z_STD_BLOCK,
                    false);
            writeGenerationSteps(
                    repo,
                    detailed,
                    EDhApiWorldGenerationStep.LIGHT,
                    EDhApiDataCompressionMode.Z_STD_BLOCK,
                    false);

            byte required = EDhApiWorldGenerationStep.FEATURES.value;
            LongArrayList children =
                    (LongArrayList) find.invoke(null, repo, parent, leaf, required);
            Assert.assertArrayEquals(new long[] {missing, partial}, children.toLongArray());
            Assert.assertEquals(5, repo.metadataReads);
            Assert.assertEquals(0, repo.existenceChecks);

            repo.metadataReads = 0;
            LongArrayList completeLeaf =
                    (LongArrayList) find.invoke(null, repo, complete, leaf, required);
            Assert.assertTrue(completeLeaf.isEmpty());
            Assert.assertEquals(1, repo.metadataReads);
            Assert.assertEquals(0, repo.existenceChecks);
        }
    }

    private static void writeGenerationSteps(
            FullDataSourceV2Repo repo,
            long pos,
            EDhApiWorldGenerationStep step,
            EDhApiDataCompressionMode mode,
            boolean legacy)
            throws IOException {
        try (FullDataSourceV2 data = FullDataSourceV2.createEmpty(pos)) {
            ByteArrayList steps = data.columnGenerationSteps;
            Arrays.fill(steps.elements(), 0, steps.size(), step.value);
            try (FullDataSourceV2DTO dto = FullDataSourceV2DTO.CreateFromDataSource(data, mode)) {
                if (legacy) {
                    dto.dataFormatVersion = FullDataSourceV2DTO.DATA_FORMAT.V2_NO_BLOCK_MODELS;
                }
                repo.save(dto);
            }
        }
    }

    private static final class MetadataCountingRepo extends FullDataSourceV2Repo {
        int metadataReads;
        int existenceChecks;

        MetadataCountingRepo(File file) throws SQLException, IOException {
            super(AbstractDhRepo.DEFAULT_DATABASE_TYPE, file);
        }

        @Override
        public boolean readColumnGenerationSteps(long pos, ByteArrayList output) {
            this.metadataReads++;
            return super.readColumnGenerationSteps(pos, output);
        }

        @Override
        public boolean existsWithKey(Long pos) {
            this.existenceChecks++;
            return super.existsWithKey(pos);
        }
    }

    private static void setTerrain(
            FullDataSourceV2 source, int x, int z, String block, EDhApiWorldGenerationStep step)
            throws Exception {
        int id =
                source.mapping.addIfNotPresentAndGetId(
                        new TestBiomeWrapper("plains"), new TestBlockStateWrapper(block));
        long point = FullDataPointUtil.encode(id, 3, 30, (byte) 0, (byte) 15);
        source.setSingleColumn(
                new LongArrayList(new long[] {point}),
                x,
                z,
                step,
                EDhApiWorldCompressionMode.MERGE_SAME_BLOCKS);
    }

    private static String getTerrainName(FullDataSourceV2 source, int x, int z) {
        int id = FullDataPointUtil.getId(source.getColumnAtRelPos(x, z).getLong(0));
        return source.mapping.getBlockStateWrapper(id).getSerialString();
    }

    @Test
    public void serverTickHealthMatchesUpstreamSortAndMean() {
        Random random = new Random(1801);
        for (int length : new int[] {1, 2, 17, 99, 100, 101, 200, 1000}) {
            for (int trial = 0; trial < 250; trial++) {
                long[] ticks = new long[length];
                for (int i = 0; i < length; i++) {
                    ticks[i] = trial % 3 == 0 ? 24999999L + random.nextInt(3)
                            : trial % 3 == 1 ? (random.nextInt(100) == 0 ? 50000000L : 1000000L)
                            : random.nextInt(80000000);
                }
                long[] original = ticks.clone();
                long[] copy = ticks.clone();
                Arrays.sort(copy);
                int index = Math.max(0, (int)Math.ceil(0.99 * length) - 1);
                boolean expected = Arrays.stream(copy).average().orElse(0) * 1e-6 < 25.0
                        && copy[index] * 1e-6 < 50.0;
                Assert.assertEquals(expected,
                        com.seibel.distanthorizons.core.util.LodUtil.areServerTicksHealthy(ticks));
                Assert.assertArrayEquals(original, ticks);
            }
        }
        Assert.assertTrue(com.seibel.distanthorizons.core.util.LodUtil.areServerTicksHealthy(new long[0]));
    }

    @Test
    public void skyMatchesSequentialPropagationAcrossCavesAndWater() throws Exception {
        long pos = DhSectionPos.encode(DhSectionPos.SECTION_BLOCK_DETAIL_LEVEL, 0, 0);
        Random random = new Random(20001);
        int[] opacity = {0, 15, 2, 0, 1, 14};
        int[] sunlight = {15, 0, 1, 2, 7, 14, 15, 15};
        for (int trial = 0; trial < 32; trial++) {
            try (FullDataSourceV2 actual = FullDataSourceV2.createEmpty(pos);
                    FullDataSourceV2 expected = FullDataSourceV2.createEmpty(pos)) {
                for (int id = 0; id < opacity.length; id++) {
                    final int value = opacity[id];
                    TestBlockStateWrapper state = new TestBlockStateWrapper("sky_" + id) {
                        @Override public int getOpacity() { return value; }
                    };
                    actual.mapping.addIfNotPresentAndGetId(new TestBiomeWrapper("sky"), state);
                    expected.mapping.addIfNotPresentAndGetId(new TestBiomeWrapper("sky"), state);
                }
                for (int i = 0; i < actual.dataPoints.length; i++) {
                    if (random.nextInt(10) == 0) continue;
                    int top = 128;
                    int count = 1 + random.nextInt(12);
                    for (int j = 0; j < count; j++) {
                        int id = random.nextInt(opacity.length);
                        if (trial < 8) id = j < 2 ? 0 : 1;
                        if (trial >= 8 && trial < 16) id = j == 0 || j == 3 ? 0 : 1;
                        int height = 1 + random.nextInt(7);
                        top -= height;
                        long point = FullDataPointUtil.encode(id, height, top,
                                (byte) random.nextInt(16), (byte) random.nextInt(16));
                        actual.dataPoints[i].add(point);
                        expected.dataPoints[i].add(point);
                    }
                    if (i % 109 == 0) {
                        actual.dataPoints[i].add(0L);
                        expected.dataPoints[i].add(0L);
                    }
                }
                int max = sunlight[trial % sunlight.length];
                referenceSky(expected, opacity, max);
                DhLightingEngine.INSTANCE.bakeDataSourceSkyLight(actual, max);
                for (int i = 0; i < actual.dataPoints.length; i++) {
                    Assert.assertEquals("trial " + trial + ", column " + i,
                            expected.dataPoints[i], actual.dataPoints[i]);
                }
            }
        }
    }

    // A18 order. Propagate after each vertical copy, even below roofs.
    private static void referenceSky(FullDataSourceV2 source, int[] opacity, int max) {
        BitSet air = new BitSet();
        for (int i = 0; i < opacity.length; i++) air.set(i, opacity[i] == 0);
        for (LongArrayList list : source.dataPoints)
            for (int i = 0; i < list.size(); i++)
                list.set(i, FullDataPointUtil.setSkyLight(list.getLong(i), 0));
        for (int z = 0; z < 64; z++) {
            for (int x = 0; x < 64; x++) {
                LongArrayList list = source.getColumnAtRelPos(x, z);
                for (int i = 0; i < list.size(); i++) {
                    long point = list.getLong(i);
                    if (!air.get(FullDataPointUtil.getId(point))) continue;
                    int light = max;
                    if (i != 0) {
                        long above = list.getLong(i - 1);
                        if (!air.get(FullDataPointUtil.getId(above))) continue;
                        light = FullDataPointUtil.getSkyLight(above);
                    }
                    point = FullDataPointUtil.setSkyLight(point, light);
                    list.set(i, point);
                    DhLightingEngine.INSTANCE.recursivelyLightAdjacentDataPoints(source, air, x, z, point);
                }
            }
        }
        for (LongArrayList list : source.dataPoints) {
            for (int i = 0; i < list.size(); i++) {
                long point = list.getLong(i);
                int light = max;
                if (i != 0) {
                    if (air.get(FullDataPointUtil.getId(point))) continue;
                    long above = list.getLong(i - 1);
                    int absorption = opacity[FullDataPointUtil.getId(above)] * FullDataPointUtil.getHeight(above);
                    light = Math.max(0, FullDataPointUtil.getSkyLight(above) - absorption);
                }
                list.set(i, FullDataPointUtil.setSkyLight(point, light));
            }
        }
    }

    @Test
    public void fourWayVotePreservesFirstMatchAndAllAirTies() throws Exception {
        FullDataPointIdMap mapping = new FullDataPointIdMap(0L);
        for (int i = 0; i < 6; i++) {
            final boolean air = i < 2;
            mapping.addIfNotPresentAndGetId(new TestBiomeWrapper("vote"),
                    new TestBlockStateWrapper("vote_" + i) {
                        @Override public boolean isAir() { return air; }
                    });
        }
        Class<?> type = Class.forName(FullDataSourceV2.class.getName() + "$MergeScratch");
        Constructor<?> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object scratch = constructor.newInstance();
        Method vote = FullDataSourceV2.class.getDeclaredMethod("determineMostCommonValueInColumnSlice",
                int[].class, FullDataPointIdMap.class, type);
        vote.setAccessible(true);
        for (int pattern = 0; pattern < 6 * 6 * 6 * 6; pattern++) {
            int[] ids = {pattern % 6, pattern / 6 % 6, pattern / 36 % 6, pattern / 216};
            int winner = ids[0], best = 0;
            for (int id : ids) {
                if (id < 2) continue;
                int count = 0;
                for (int other : ids) if (id == other) count++;
                if (count > best) {
                    winner = id;
                    best = count;
                }
            }
            Assert.assertEquals(Arrays.toString(ids), winner, vote.invoke(null, ids, mapping, scratch));
        }
    }

    @Test
    public void decodedPaletteDetectsRealChangesAndPreservesPendingFlags() throws Exception {
        long pos = DhSectionPos.encode(DhSectionPos.SECTION_BLOCK_DETAIL_LEVEL, 0, 0);
        IWrapperFactory factory = (IWrapperFactory) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {IWrapperFactory.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getDelayedSetupComplete": return true;
                        case "deserializeBiomeWrapperOrGetDefault": return new TestBiomeWrapper((String) args[0]);
                        case "deserializeBlockStateWrapperOrGetDefault": return new TestBlockStateWrapper((String) args[0]);
                        default: throw new AssertionError(method);
                    }
                });
        ILevelWrapper level = (ILevelWrapper) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {ILevelWrapper.class},
                (proxy, method, args) -> { throw new AssertionError(method); });
        SingletonInjector.INSTANCE.bind(IWrapperFactory.class, factory);
        try (FullDataSourceV2 source = FullDataSourceV2.createEmpty(pos);
                FullDataSourceV2 replacement = FullDataSourceV2.createEmpty(pos)) {
            setTerrain(source, 0, 0, "stone", EDhApiWorldGenerationStep.LIGHT);
            setTerrain(replacement, 0, 0, "dirt", EDhApiWorldGenerationStep.LIGHT);
            try (FullDataSourceV2DTO dto = FullDataSourceV2DTO.CreateFromDataSource(
                            source, EDhApiDataCompressionMode.Z_STD_BLOCK);
                    FullDataSourceV2 loaded = dto.createDataSource(level, null)) {
                Assert.assertFalse(loaded.updateFromDataSource(source));
                Assert.assertEquals(1, loaded.mapping.size());
                source.applyToParent = true;
                Assert.assertTrue(loaded.updateFromDataSource(source));
                Assert.assertEquals(Boolean.TRUE, loaded.applyToParent);
                Assert.assertFalse(loaded.updateFromDataSource(source));
                Assert.assertTrue(loaded.updateFromDataSource(replacement));
                Assert.assertEquals("dirt", getTerrainName(loaded, 0, 0));
            }
            // Retain duplicate forward IDs. The reverse lookup follows addAll's last-ID rule.
            source.mapping.addAll(sourceMappingCopy(source));
            try (FullDataSourceV2DTO dto = FullDataSourceV2DTO.CreateFromDataSource(
                            source, EDhApiDataCompressionMode.UNCOMPRESSED);
                    FullDataSourceV2 loaded = dto.createDataSource(level, null)) {
                Assert.assertEquals(2, loaded.mapping.size());
                Assert.assertEquals(1, loaded.mapping.addIfNotPresentAndGetId(
                        new TestBiomeWrapper("plains"), new TestBlockStateWrapper("stone")));
                Assert.assertEquals(2, loaded.mapping.size());
                loaded.mapping.clear(pos);
                Assert.assertEquals(0, loaded.mapping.addIfNotPresentAndGetId(
                        new TestBiomeWrapper("plains"), new TestBlockStateWrapper("stone")));
            }
        } finally {
            SingletonInjector.INSTANCE.unbindAll(IWrapperFactory.class);
        }
    }

    private static FullDataPointIdMap sourceMappingCopy(FullDataSourceV2 source) {
        FullDataPointIdMap copy = new FullDataPointIdMap(source.getPos());
        copy.addAll(source.mapping);
        return copy;
    }

    @Test
    public void fullAndEdgeDecodesPreserveEmptyColumnsAndAllLightBytes() throws Exception {
        long pos = DhSectionPos.encode(DhSectionPos.SECTION_BLOCK_DETAIL_LEVEL, -3, 1);
        try (FullDataSourceV2 source = FullDataSourceV2.createEmpty(pos)) {
            for (int i = 0; i < 256; i++) {
                long point = FullDataPointUtil.encode(42, 8, 24, (byte) (i >>> 4), (byte) (i & 15));
                Assert.assertEquals(point, FullDataPointUtil.setPackedLight(
                        FullDataPointUtil.encode(42, 8, 24, (byte) 15, (byte) 15), i));
                source.getColumnAtRelPos(i % 64, i / 64).add(point);
            }
            for (EDhApiDataCompressionMode codec : new EDhApiDataCompressionMode[] {
                    EDhApiDataCompressionMode.UNCOMPRESSED, EDhApiDataCompressionMode.Z_STD_BLOCK,
                    EDhApiDataCompressionMode.LZ4}) {
                try (FullDataSourceV2DTO dto = FullDataSourceV2DTO.CreateFromDataSource(source, codec);
                        FullDataSourceV2 full = dto.createUnitTestDataSource()) {
                    Assert.assertArrayEquals(source.dataPoints, full.dataPoints);
                    dto.compressedDataByteArray.clear();
                    dto.compressedDataByteArray.addAll(dto.compressedNorthAdjDataByteArray);
                    try (FullDataSourceV2 edge = dto.createUnitTestDataSource(
                            com.seibel.distanthorizons.core.enums.EDhDirection.NORTH)) {
                        for (int x = 0; x < 64; x++) {
                            Assert.assertEquals(source.getColumnAtRelPos(x, 0), edge.getColumnAtRelPos(x, 0));
                            Assert.assertEquals(new LongArrayList(new long[] {0}), edge.getColumnAtRelPos(x, 1));
                        }
                    }
                }
            }
        }
    }

    @Test
    public void parentReusesOnlyItsOwnColumns() throws Exception {
        long childPos = DhSectionPos.encode(DhSectionPos.SECTION_BLOCK_DETAIL_LEVEL, 0, 0);
        long parentPos = DhSectionPos.getParentPos(childPos);
        try (FullDataSourceV2 parent = FullDataSourceV2.createEmpty(parentPos);
                FullDataSourceV2 child = FullDataSourceV2.createEmpty(childPos)) {
            TestBiomeWrapper biome = new TestBiomeWrapper("plains");
            int id = child.mapping.addIfNotPresentAndGetId(biome, new TestBlockStateWrapper("stone"));
            for (int i = 0; i < 4; i++) {
                LongArrayList column = child.getColumnAtRelPos(i / 2, i % 2);
                column.add(FullDataPointUtil.encode(id, 5, 0, (byte) 3, (byte) 7));
            }
            LongArrayList owned = parent.getColumnAtRelPos(0, 0);
            Assert.assertTrue(parent.updateFromDataSource(child));
            Assert.assertSame(owned, parent.getColumnAtRelPos(0, 0));
            Assert.assertEquals(1, owned.size());
            long original = owned.getLong(0);
            // Deliberately share this list with another child coordinate, then change the parent.
            child.setSingleColumn(owned, 3, 3, EDhApiWorldGenerationStep.LIGHT,
                    EDhApiWorldCompressionMode.VISUALLY_EQUAL);
            for (int i = 0; i < 4; i++) {
                child.getColumnAtRelPos(i / 2, i % 2).set(0, FullDataPointUtil.setHeight(original, 7));
            }
            Assert.assertTrue(parent.updateFromDataSource(child));
            Assert.assertNotSame(owned, parent.getColumnAtRelPos(0, 0));
            Assert.assertEquals(7, FullDataPointUtil.getHeight(parent.getColumnAtRelPos(0, 0).getLong(0)));
            Assert.assertEquals(original, child.getColumnAtRelPos(3, 3).getLong(0));
        }
    }

    @Test
    public void paletteHashMatchesTheOriginalRecurrence() {
        long pos = DhSectionPos.encode(DhSectionPos.SECTION_BLOCK_DETAIL_LEVEL, -5, 3);
        FullDataPointIdMap palette = new FullDataPointIdMap(pos);
        ArrayList<com.seibel.distanthorizons.core.dataObjects.BlockBiomeWrapperPair> entries = new ArrayList<>();
        TestBiomeWrapper biome = new TestBiomeWrapper("plains");
        for (int i = 0; i < 140; i++) {
            TestBlockStateWrapper state = new TestBlockStateWrapper("hash_" + i);
            entries.add(com.seibel.distanthorizons.core.dataObjects.BlockBiomeWrapperPair.get(state, biome));
            palette.addIfNotPresentAndGetId(biome, state);
            int expected = DhSectionPos.hashCode(pos);
            for (int j = 0; j < entries.size(); j++) expected = 31 * expected + entries.hashCode();
            Assert.assertEquals(expected, palette.hashCode());
        }
    }
}
