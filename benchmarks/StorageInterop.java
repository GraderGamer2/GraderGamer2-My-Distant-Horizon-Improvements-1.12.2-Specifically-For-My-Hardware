import com.seibel.distanthorizons.api.enums.config.EDhApiDataCompressionMode;
import com.seibel.distanthorizons.api.enums.config.EDhApiWorldCompressionMode;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import com.seibel.distanthorizons.core.enums.EDhDirection;
import com.seibel.distanthorizons.core.pos.DhSectionPos;
import com.seibel.distanthorizons.core.sql.dto.FullDataSourceV2DTO;
import com.seibel.distanthorizons.core.sql.repo.AbstractDhRepo;
import com.seibel.distanthorizons.core.sql.repo.FullDataSourceV2Repo;
import com.seibel.distanthorizons.core.util.FullDataPointUtil;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import testItems.wrappers.TestBiomeWrapper;
import testItems.wrappers.TestBlockStateWrapper;

import java.io.File;
import java.util.Random;

/** Run a writer and a reader in separate JVMs with different DH JARs. Only use disposable fixtures. */
public final class StorageInterop {
    private static final EDhApiDataCompressionMode[] CODECS = {
        EDhApiDataCompressionMode.UNCOMPRESSED, EDhApiDataCompressionMode.Z_STD_BLOCK,
        EDhApiDataCompressionMode.LZ4, EDhApiDataCompressionMode.LZMA2
    };
    private static final EDhDirection[] SIDES = {
        EDhDirection.NORTH, EDhDirection.SOUTH, EDhDirection.EAST, EDhDirection.WEST
    };

    private static FullDataSourceV2 fixture(int index) throws Exception {
        long pos = DhSectionPos.encode(DhSectionPos.SECTION_BLOCK_DETAIL_LEVEL, -17, 63 + index);
        FullDataSourceV2 tile = FullDataSourceV2.createEmpty(pos);
        TestBiomeWrapper biome = new TestBiomeWrapper("fixture:biome");
        for (int id = 0; id < 160; id++)
            tile.mapping.addIfNotPresentAndGetId(biome, new TestBlockStateWrapper("fixture:block" + id));
        Random random = new Random(5022 + index);
        for (int x = 0; x < 64; x++) {
            for (int z = 0; z < 64; z++) {
                if (random.nextInt(10) == 0) continue;
                int top = 256;
                LongArrayList column = tile.getColumnAtRelPos(x, z);
                int count = random.nextInt(16) + 1;
                for (int j = 0; j < count; j++) {
                    int height = j == count - 1 ? top : 1 + random.nextInt(9);
                    top -= height;
                    column.add(FullDataPointUtil.encode(random.nextInt(160), height, top,
                            (byte) random.nextInt(16), (byte) random.nextInt(16)));
                    if (random.nextBoolean()) top--;
                }
                tile.setSingleColumn(column, x, z, EDhApiWorldGenerationStep.LIGHT,
                        EDhApiWorldCompressionMode.VISUALLY_EQUAL);
            }
        }
        tile.isEmpty = false;
        return tile;
    }

    private static void verify(FullDataSourceV2 source, FullDataSourceV2 decoded, EDhDirection edge) {
        if (source.getPos() != decoded.getPos() || !source.columnGenerationSteps.equals(decoded.columnGenerationSteps)
                || (edge == null && !source.columnWorldCompressionMode.equals(decoded.columnWorldCompressionMode)))
            throw new AssertionError("section metadata");
        for (int x = 0; x < 64; x++) {
            for (int z = 0; z < 64; z++) {
                boolean present = edge == null || edge == EDhDirection.NORTH && z == 0
                        || edge == EDhDirection.SOUTH && z == 63 || edge == EDhDirection.EAST && x == 63
                        || edge == EDhDirection.WEST && x == 0;
                LongArrayList actual = decoded.getColumnAtRelPos(x, z);
                if (present ? !source.getColumnAtRelPos(x, z).equals(actual)
                        : actual.size() != 1 || actual.getLong(0) != FullDataPointUtil.EMPTY_DATA_POINT)
                    throw new AssertionError("mismatch at " + x + "," + z + " edge " + edge);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        File file = new File(args[1]);
        boolean write = args[0].equals("write");
        if (!write && !args[0].equals("read")) throw new IllegalArgumentException(args[0]);
        if (write ? !file.createNewFile() : !file.isFile()) throw new IllegalArgumentException("fixture path");
        try (FullDataSourceV2Repo repo = new FullDataSourceV2Repo(AbstractDhRepo.DEFAULT_DATABASE_TYPE, file)) {
            for (int i = 0; i < CODECS.length; i++) {
                try (FullDataSourceV2 source = fixture(i)) {
                    if (write) {
                        try (FullDataSourceV2DTO dto = FullDataSourceV2DTO.CreateFromDataSource(source, CODECS[i])) {
                            repo.save(dto);
                        }
                    }
                    try (FullDataSourceV2DTO dto = repo.getByKey(source.getPos());
                            FullDataSourceV2 decoded = dto.createUnitTestDataSource()) {
                        verify(source, decoded, null);
                    }
                    for (EDhDirection edge : SIDES) {
                        try (FullDataSourceV2DTO dto = repo.getAdjByPosAndDirection(source.getPos(), edge);
                                FullDataSourceV2 decoded = dto.createUnitTestDataSource(edge)) {
                            verify(source, decoded, edge);
                        }
                    }
                    System.out.println("PASS " + args[0] + " " + CODECS[i]);
                }
            }
        }
    }
}
