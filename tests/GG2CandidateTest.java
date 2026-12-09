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

 @Test public void bulkMetadataSerializationPreservesExactBytes() throws Exception {
   Class<?> dto=com.seibel.distanthorizons.core.sql.dto.FullDataSourceV2DTO.class;
   byte[] raw=new byte[4096];new Random(77).nextBytes(raw);
   ByteArrayList input=new ByteArrayList(raw); input.ensureCapacity(raw.length+500);
   for(String method:new String[]{"writeGenerationStepsToBlob","writeWorldCompressionModeToBlob"}){
     java.lang.reflect.Method m=dto.getDeclaredMethod(method,ByteArrayList.class,ByteArrayList.class,EDhApiDataCompressionMode.class);
     m.setAccessible(true);
     for(EDhApiDataCompressionMode mode:new EDhApiDataCompressionMode[]{EDhApiDataCompressionMode.UNCOMPRESSED,EDhApiDataCompressionMode.Z_STD_BLOCK}){
       ByteArrayList output=new ByteArrayList();m.invoke(null,input,output,mode);
       Assert.assertArrayEquals(raw,mode==EDhApiDataCompressionMode.UNCOMPRESSED?output.toByteArray():Zstd.decompress(output.toByteArray(),raw.length));
     }
   }
 }
 @Test public void packedTerrainRoundTrip() throws Exception {
   Class<?> dto=com.seibel.distanthorizons.core.sql.dto.FullDataSourceV2DTO.class;
   Class<?> cols=it.unimi.dsi.fastutil.longs.LongArrayList[].class;
   Class<?> dir=com.seibel.distanthorizons.core.enums.EDhDirection.class;
   java.lang.reflect.Method write=dto.getDeclaredMethod("writeDataSourceDataArrayToBlobV2",cols,ByteArrayList.class,dir,EDhApiDataCompressionMode.class);
   java.lang.reflect.Method read=dto.getDeclaredMethod("readBlobToDataSourceDataArrayV2",ByteArrayList.class,cols,dir,EDhApiDataCompressionMode.class);
   write.setAccessible(true);read.setAccessible(true);
   int w=com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2.WIDTH;
   it.unimi.dsi.fastutil.longs.LongArrayList[] input=new it.unimi.dsi.fastutil.longs.LongArrayList[w*w],output=new it.unimi.dsi.fastutil.longs.LongArrayList[w*w];
   for(int i=0;i<w*w;i++){input[i]=new it.unimi.dsi.fastutil.longs.LongArrayList();output[i]=new it.unimi.dsi.fastutil.longs.LongArrayList();if(i%5==0)input[i].add(com.seibel.distanthorizons.core.util.FullDataPointUtil.encode(1+i%11,3,11,(byte)(i%16),(byte)(i%16)));}
   for(EDhApiDataCompressionMode mode:new EDhApiDataCompressionMode[]{EDhApiDataCompressionMode.UNCOMPRESSED,EDhApiDataCompressionMode.Z_STD_BLOCK}){
     ByteArrayList encoded=new ByteArrayList();write.invoke(null,input,encoded,null,mode);read.invoke(null,encoded,output,null,mode);
     for(int x=1;x<w-1;x++)for(int z=1;z<w-1;z++){int i=com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2.relativePosToIndex(x,z);Assert.assertEquals(input[i],output[i]);}
   }
 }

 @Test public void fastutil821EmptyBackingArrayResize() {
   it.unimi.dsi.fastutil.longs.LongArrayList longs=new it.unimi.dsi.fastutil.longs.LongArrayList();
   it.unimi.dsi.fastutil.shorts.ShortArrayList shorts=new it.unimi.dsi.fastutil.shorts.ShortArrayList();
   it.unimi.dsi.fastutil.bytes.ByteArrayList bytes=new it.unimi.dsi.fastutil.bytes.ByteArrayList();
   it.unimi.dsi.fastutil.chars.CharArrayList chars=new it.unimi.dsi.fastutil.chars.CharArrayList();
   for(int count:new int[]{0,1,9,100,0,2,1000}){
     com.seibel.distanthorizons.core.util.ListUtil.clearAndSetSize(longs,count);
     com.seibel.distanthorizons.core.util.ListUtil.clearAndSetSize(shorts,count);
     com.seibel.distanthorizons.core.util.ListUtil.clearAndSetSize(bytes,count);
     com.seibel.distanthorizons.core.util.ListUtil.clearAndSetSize(chars,count);
     Assert.assertEquals(count,longs.size());Assert.assertEquals(count,shorts.size());
     Assert.assertEquals(count,bytes.size());Assert.assertEquals(count,chars.size());
     for(int i=0;i<count;i++){Assert.assertEquals(0L,longs.getLong(i));Assert.assertEquals(0,shorts.getShort(i));Assert.assertEquals(0,bytes.getByte(i));Assert.assertEquals(0,chars.getChar(i));}
     if(count>0){longs.set(0,7L);shorts.set(0,(short)7);bytes.set(0,(byte)7);chars.set(0,(char)7);}
   }
 }

 @Test public void descendingColumnLookupMatchesLinearSearch() throws Exception {
   Random rng=new Random(882);
   for(int trial=0;trial<128;trial++){
     it.unimi.dsi.fastutil.longs.LongArrayList column=new it.unimi.dsi.fastutil.longs.LongArrayList();
     int y=300;
     for(int i=0;i<trial && y>5;i++){int height=1+rng.nextInt(5);y-=height;if(y<0)break;column.add(com.seibel.distanthorizons.core.util.FullDataPointUtil.encode(1,height,y,(byte)0,(byte)0));y-=rng.nextInt(3);}
     for(int target=-1;target<=305;target++){
       int expected=-1;
       for(int j=0;j<column.size();j++)if(com.seibel.distanthorizons.core.util.FullDataPointUtil.getBottomY(column.getLong(j))<=target){expected=j;break;}
       Assert.assertEquals(expected,com.seibel.distanthorizons.core.util.FullDataPointUtil.findFirstBottomAtOrBelow(column,target));
     }
   }
 }
 @Test public void compressionScratchConcurrentAndOversize() throws Exception {
   ExecutorService pool=Executors.newFixedThreadPool(8);
   try {
     java.util.ArrayList<Future<?>> tasks=new java.util.ArrayList<>();
     for(int worker=0;worker<8;worker++){final int id=worker;tasks.add(pool.submit(()->{
       for(int size:new int[]{1,4096,65536,600000,131072,7}){
         byte[] raw=new byte[size];new Random(size+id).nextBytes(raw);
         ByteArrayList dst=new ByteArrayList();
         try(DhDataOutputStream stream=DhDataOutputStream.create(EDhApiDataCompressionMode.Z_STD_BLOCK,dst)){stream.write(raw);}
         Assert.assertArrayEquals(raw,Zstd.decompress(dst.toByteArray(),size));
       }
       return null;
     }));}
     for(Future<?> task:tasks)task.get(60,TimeUnit.SECONDS);
   }finally{pool.shutdownNow();}
 }
 @Test public void powerOfTwoQuadBoundaryMatchesFloorDivision() {
   for(int width:new int[]{16,2048})for(int x=Short.MIN_VALUE;x<=Short.MAX_VALUE;x++)Assert.assertEquals(Math.floorDiv(x,width),x>>Integer.numberOfTrailingZeros(width));
 }
}
