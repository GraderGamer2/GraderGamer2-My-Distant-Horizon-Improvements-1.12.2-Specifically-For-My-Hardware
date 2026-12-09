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

 @Test public void sortedTransitionBoundaries() throws Exception {
   Class<?> c = com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2.class;
   java.lang.reflect.Method method=c.getDeclaredMethod("collectYTransitions",it.unimi.dsi.fastutil.longs.LongArrayList[].class);
   method.setAccessible(true);
   Random rng=new Random(349);
   for(int trial=0;trial<64;trial++){
     it.unimi.dsi.fastutil.longs.LongArrayList[] columns=new it.unimi.dsi.fastutil.longs.LongArrayList[4];
     java.util.TreeSet<Integer> expected=new java.util.TreeSet<>();
     for(int i=0;i<4;i++){
       columns[i]=new it.unimi.dsi.fastutil.longs.LongArrayList();
       for(int j=0;j<trial;j++){
         int bottom=rng.nextInt(200),height=1+rng.nextInt(32);
         columns[i].add(com.seibel.distanthorizons.core.util.FullDataPointUtil.encode(1,height,bottom,(byte)0,(byte)0));
         expected.add(bottom);expected.add(bottom+height);
       }
     }
     it.unimi.dsi.fastutil.ints.IntArrayList result=(it.unimi.dsi.fastutil.ints.IntArrayList)method.invoke(null,(Object)columns);
     Assert.assertEquals(new java.util.ArrayList<Integer>(expected),result);
   }
 }
 @Test public void pooledDecodeAndVarints() throws Exception {
   int[] numbers={0,1,127,128,255,16383,16384,2097151,2097152,Integer.MAX_VALUE};
   for(int trial=0;trial<10;trial++){
     ByteArrayList dst=new ByteArrayList();
     try(DhDataOutputStream stream=DhDataOutputStream.create(EDhApiDataCompressionMode.Z_STD_BLOCK,dst)){
       for(int n:numbers)com.seibel.distanthorizons.core.sql.dto.util.VarintUtil.writeVarint(stream,n);
     }
     dst.ensureCapacity(dst.size()+512);
     try(com.seibel.distanthorizons.core.util.objects.pooling.PhantomArrayList.PhantomArrayListCheckout checkout =
         com.seibel.distanthorizons.core.sql.dto.FullDataSourceV2DTO.ARRAY_LIST_POOL.checkoutByteArrays(1);
         com.seibel.distanthorizons.core.util.objects.dataStreams.DhDataInputStream stream =
         com.seibel.distanthorizons.core.util.objects.dataStreams.DhDataInputStream.create(dst,EDhApiDataCompressionMode.Z_STD_BLOCK,checkout)){
       for(int n:numbers)Assert.assertEquals(n,com.seibel.distanthorizons.core.sql.dto.util.VarintUtil.readVarint(stream));
       Assert.assertEquals(-1,stream.read());
     }
   }
 }

 @Test public void rollingAverageCorrectDuringWarmupAndWrap() {
   com.seibel.distanthorizons.core.util.objects.RollingAverage a=new com.seibel.distanthorizons.core.util.objects.RollingAverage(3);
   Assert.assertTrue(Double.isNaN(a.getAverage()));
   a.add(2); Assert.assertEquals(2,a.getAverage(),0);
   a.add(4); Assert.assertEquals(3,a.getAverage(),0);
   a.add(6); Assert.assertEquals(4,a.getAverage(),0);
   a.add(8); Assert.assertEquals(6,a.getAverage(),0);
   Assert.assertEquals(4L,a.getLifetimeCount());
   a.clear(); Assert.assertEquals(0L,a.getLifetimeCount());
 }
 @Test public void transitionScratchCanBeReusedWithoutStaleBoundaries() throws Exception {
   Class<?> c=com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2.class;
   java.lang.reflect.Method m=c.getDeclaredMethod("collectYTransitions",it.unimi.dsi.fastutil.longs.LongArrayList[].class,java.util.BitSet.class,it.unimi.dsi.fastutil.ints.IntArrayList.class);
   m.setAccessible(true);
   java.util.BitSet bits=new java.util.BitSet();
   it.unimi.dsi.fastutil.ints.IntArrayList result=new it.unimi.dsi.fastutil.ints.IntArrayList();
   it.unimi.dsi.fastutil.longs.LongArrayList[] columns=new it.unimi.dsi.fastutil.longs.LongArrayList[4];
   columns[0]=new it.unimi.dsi.fastutil.longs.LongArrayList();
   columns[0].add(com.seibel.distanthorizons.core.util.FullDataPointUtil.encode(1,20,100,(byte)0,(byte)0));
   Assert.assertEquals(java.util.Arrays.asList(100,120),m.invoke(null,columns,bits,result));
   columns[0].clear();
   columns[0].add(com.seibel.distanthorizons.core.util.FullDataPointUtil.encode(1,3,0,(byte)0,(byte)0));
   Assert.assertEquals(java.util.Arrays.asList(0,3),m.invoke(null,columns,bits,result));
 }
}
