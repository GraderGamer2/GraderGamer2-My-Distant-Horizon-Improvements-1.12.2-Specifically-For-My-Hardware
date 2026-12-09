import java.lang.reflect.Method;
import java.nio.file.*;
import java.sql.*;
import java.util.Arrays;
import java.util.Random;

public class ShadedNativeSmoke {
    public static void main(String[] args) throws Exception {
        String mode = args[0];
        Path exchange = Paths.get(args[1]);
        Files.createDirectories(exchange);
        Class<?> z = Class.forName("dhcomgithubluben.zstd.Zstd");
        Method compress = z.getMethod("compress", byte[].class, int.class),
                decompress = z.getMethod("decompress", byte[].class, int.class);
        for (int size : new int[] {1, 127, 4096, 65536, 1048576}) {
            byte[] data = new byte[size];
            new Random(size).nextBytes(data);
            if (size > 1000) Arrays.fill(data, 0, size / 2, (byte) 42);
            byte[] frame = (byte[]) compress.invoke(null, data, 3);
            if (!Arrays.equals(data, (byte[]) decompress.invoke(null, frame, size)))
                throw new AssertionError("roundtrip " + size);
            Path old = exchange.resolve("baseline-" + size + ".zst"),
                    newer = exchange.resolve("native-" + size + ".zst");
            if (mode.equals("baseline")) Files.write(old, frame);
            else if (mode.equals("native")) {
                if (!Arrays.equals(
                        data, (byte[]) decompress.invoke(null, Files.readAllBytes(old), size)))
                    throw new AssertionError("baseline decode");
                Files.write(newer, frame);
            } else if (!Arrays.equals(
                    data, (byte[]) decompress.invoke(null, Files.readAllBytes(newer), size)))
                throw new AssertionError("native decode");
        }
        // Exercise the actual shaded LZ4/XXHash factories; native loading is reported, not assumed.
        Class<?> lf = Class.forName("DistantHorizons.libraries.jpountz.lz4.LZ4Factory");
        Object factory = lf.getMethod("fastestInstance").invoke(null);
        Object lz = lf.getMethod("fastCompressor").invoke(factory),
                ld = lf.getMethod("fastDecompressor").invoke(factory);
        Class<?> lc = Class.forName("DistantHorizons.libraries.jpountz.lz4.LZ4Compressor"),
                ldc = Class.forName("DistantHorizons.libraries.jpountz.lz4.LZ4FastDecompressor");
        byte[] ldata = new byte[65536];
        new Random(19).nextBytes(ldata);
        Arrays.fill(ldata, 0, 32768, (byte) 17);
        byte[] lframe = (byte[]) lc.getMethod("compress", byte[].class).invoke(lz, (Object) ldata);
        Method ldecode = ldc.getMethod("decompress", byte[].class, int.class);
        if (!Arrays.equals(ldata, (byte[]) ldecode.invoke(ld, lframe, ldata.length)))
            throw new AssertionError("LZ4 roundtrip");
        Path lbase = exchange.resolve("baseline.lz4"), lnative = exchange.resolve("native.lz4");
        if (mode.equals("baseline")) Files.write(lbase, lframe);
        else if (mode.equals("native")) {
            if (!Arrays.equals(
                    ldata, (byte[]) ldecode.invoke(ld, Files.readAllBytes(lbase), ldata.length)))
                throw new AssertionError("LZ4 baseline decode");
            Files.write(lnative, lframe);
        } else if (!Arrays.equals(
                ldata, (byte[]) ldecode.invoke(ld, Files.readAllBytes(lnative), ldata.length)))
            throw new AssertionError("LZ4 native decode");
        Class<?> xf = Class.forName("DistantHorizons.libraries.jpountz.xxhash.XXHashFactory"),
                xh = Class.forName("DistantHorizons.libraries.jpountz.xxhash.XXHash32");
        Object xfactory = xf.getMethod("fastestInstance").invoke(null),
                x32 = xf.getMethod("hash32").invoke(xfactory);
        int checksum =
                (Integer)
                        xh.getMethod("hash", byte[].class, int.class, int.class, int.class)
                                .invoke(x32, ldata, 0, ldata.length, 42);
        Path hashPath = exchange.resolve("xxhash.txt");
        if (mode.equals("baseline"))
            Files.write(
                    hashPath,
                    Integer.toString(checksum)
                            .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        else if (checksum
                != Integer.parseInt(
                        new String(
                                Files.readAllBytes(hashPath),
                                java.nio.charset.StandardCharsets.US_ASCII)))
            throw new AssertionError("XXHash mismatch");
        Class<?> xh64 = Class.forName("DistantHorizons.libraries.jpountz.xxhash.XXHash64");
        Object x64 = xf.getMethod("hash64").invoke(xfactory);
        Method hash64 = xh64.getMethod("hash", byte[].class, int.class, int.class, long.class);
        long slice = (Long) hash64.invoke(x64, ldata, 17, ldata.length - 34, 42L);
        byte[] copied = Arrays.copyOfRange(ldata, 17, ldata.length - 17);
        if (slice != (Long) hash64.invoke(x64, copied, 0, copied.length, 42L))
            throw new AssertionError("XXHash64 sliced input");
        Path hash64Path = exchange.resolve("xxhash64.txt");
        if (mode.equals("baseline")) Files.writeString(hash64Path, Long.toString(slice));
        else if (slice != Long.parseLong(Files.readString(hash64Path)))
            throw new AssertionError("XXHash64 cross-JAR mismatch");
        for (Class<?> type : new Class<?>[] {lf, xf}) {
            try {
                System.out.println(
                        type.getName()
                                + " native factory: "
                                + type.getMethod("nativeInstance").invoke(null));
            } catch (java.lang.reflect.InvocationTargetException failure) {
                System.out.println(type.getName() + " native unavailable: " + failure.getCause());
            }
        }
        System.out.println(
                "LZ4 factory: "
                        + factory
                        + " compressor "
                        + lz.getClass().getName()
                        + "; XXHash factory: "
                        + xfactory);
        Class.forName("dh_sqlite.JDBC");
        try (Connection c =
                        DriverManager.getConnection(
                                "jdbc:dh_sqlite:"
                                        + exchange.resolve("interop.sqlite").toAbsolutePath());
                Statement s = c.createStatement()) {
            try (ResultSet rs = s.executeQuery("PRAGMA integrity_check")) {
                if (!rs.next() || !rs.getString(1).equals("ok"))
                    throw new AssertionError("integrity");
            }
            if (mode.equals("baseline")) {
                s.execute("CREATE TABLE sample (id INTEGER PRIMARY KEY,payload TEXT)");
                s.execute("INSERT INTO sample VALUES (1,'baseline')");
            } else {
                try (ResultSet rs = s.executeQuery("SELECT payload FROM sample WHERE id=1")) {
                    if (!rs.next() || !rs.getString(1).equals("baseline"))
                        throw new AssertionError("baseline db");
                }
                if (mode.equals("native")) s.execute("INSERT INTO sample VALUES (2,'native')");
                else
                    try (ResultSet rs = s.executeQuery("SELECT payload FROM sample WHERE id=2")) {
                        if (!rs.next() || !rs.getString(1).equals("native"))
                            throw new AssertionError("native db");
                    }
            }
        }
        System.out.println("Shaded JNI and SQLite interop passed: " + mode);
    }
}
