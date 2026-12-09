import com.github.luben.zstd.Zstd;
import java.util.Arrays;
import java.util.Random;
public class NativeSmoke {
 public static void main(String[] args) {
   for(int size:new int[]{1,127,4096,65536,1048576}) {
     byte[] data=new byte[size];new Random(size).nextBytes(data);
     byte[] compressed=Zstd.compress(data,3);
     if(!Arrays.equals(data,Zstd.decompress(compressed,size)))throw new AssertionError("roundtrip "+size);
   }
   System.out.println("Native Zstd roundtrip passed");
 }
}
