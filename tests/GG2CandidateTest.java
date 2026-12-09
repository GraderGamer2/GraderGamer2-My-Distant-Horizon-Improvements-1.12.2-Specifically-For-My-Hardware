package tests;
import com.seibel.distanthorizons.core.api.internal.chunkUpdating.ChunkPosQueue;
import com.seibel.distanthorizons.core.api.internal.chunkUpdating.ChunkUpdateData;
import com.seibel.distanthorizons.core.pos.DhChunkPos;
import com.seibel.distanthorizons.core.pos.blockPos.DhBlockPosMutable;
import com.seibel.distanthorizons.core.util.objects.dataStreams.DhDataOutputStream;
import com.seibel.distanthorizons.api.enums.config.EDhApiDataCompressionMode;
import com.github.luben.zstd.Zstd;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import org.junit.Test;
import org.junit.Assert;
import java.util.Random;
import java.util.concurrent.*;
public class GG2CandidateTest {
 @Test public void queueOrdering() {
   ChunkPosQueue q = new ChunkPosQueue();
   ChunkUpdateData near = new ChunkUpdateData(null,null), far = new ChunkUpdateData(null,null), equal = new ChunkUpdateData(null,null);
   q.addItem(new DhChunkPos(1,0), near); q.addItem(new DhChunkPos(10,0), far); q.addItem(new DhChunkPos(-1,0), equal);
   q.addItem(new DhChunkPos(1,0), far); Assert.assertEquals(3,q.getQueuedCount());
   Assert.assertSame(far,q.popFurthest()); q.setCenterChunkPos(new DhBlockPosMutable(32,0,0));
   Assert.assertSame(near,q.popClosest()); Assert.assertSame(equal,q.popClosest()); Assert.assertTrue(q.isEmpty());
 }
 @Test public void concurrentInsertAndRecenter() throws Exception {
   ChunkPosQueue q = new ChunkPosQueue(); ExecutorService e = Executors.newFixedThreadPool(5);
   try {
     Future<?>[] f = new Future<?>[5];
     for(int i=0;i<4;i++){ final int worker=i; f[i]=e.submit(()->{for(int j=0;j<1000;j++)q.addItem(new DhChunkPos(worker,j),new ChunkUpdateData(null,null));}); }
     f[4]=e.submit(()->{for(int j=0;j<100;j++)q.setCenterChunkPos(new DhBlockPosMutable(j*16,0,-j*16));});
     for(Future<?> x:f)x.get(30,TimeUnit.SECONDS);
     Assert.assertEquals(4000,q.getQueuedCount());
     for(int j=0;j<4000;j++)Assert.assertNotNull((j%2==0)?q.popClosest():q.popFurthest());
     Assert.assertTrue(q.isEmpty()); Assert.assertNull(q.popClosest());
   } finally {e.shutdownNow();}
 }
 @Test public void compressionRoundTrip() throws Exception {
   for(int len:new int[]{1,127,4096,65536,262144}){
     byte[] raw=new byte[len];new Random(3241+len).nextBytes(raw);
     for(EDhApiDataCompressionMode mode:new EDhApiDataCompressionMode[]{EDhApiDataCompressionMode.UNCOMPRESSED,EDhApiDataCompressionMode.Z_STD_BLOCK}){
       ByteArrayList dst=new ByteArrayList();
       try(DhDataOutputStream stream=DhDataOutputStream.create(mode,dst)){stream.write(raw);}
       Assert.assertArrayEquals(raw,mode==EDhApiDataCompressionMode.UNCOMPRESSED?dst.toByteArray():Zstd.decompress(dst.toByteArray(),len));
     }
   }
 }
}
