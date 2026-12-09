package com.seibel.distanthorizons.core.util.objects.dataStreams;

import com.github.luben.zstd.Zstd;
import com.github.luben.zstd.ZstdDecompressCtx;
import com.github.luben.zstd.ZstdException;
import com.seibel.distanthorizons.core.util.objects.pooling.PhantomArrayList.PhantomArrayListCheckout;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;

import java.util.concurrent.ArrayBlockingQueue;

public class PooledZstdDecompressor
{
	/** reuse the ZStd native context for a minor speed improvement */
	private static final ArrayBlockingQueue<ZstdDecompressCtx> ZSTD_CONTEXT_CACHE = new ArrayBlockingQueue<>(16);
	
	
	
	/**
	 * Replaces {@link Zstd#decompress} so we can use a pooled byte array
	 * which significantly reduces GC pressure.
	 */
	public static ByteArrayList decompressFrame(byte[] src, PhantomArrayListCheckout checkout) throws ZstdException
	{
		return decompressFrame(src, src.length, checkout);
	}
	public static ByteArrayList decompressFrame(byte[] src, int length, PhantomArrayListCheckout checkout) throws ZstdException
	{
		if (length < 0 || length > src.length) throw new IllegalArgumentException("Invalid compressed size");
		long frameSize = Zstd.findFrameCompressedSize(src, 0, length);
		if (Zstd.isError(frameSize)) throw new ZstdException(frameSize);
		if (frameSize <= 0 || frameSize > length) throw new ZstdException(Zstd.errGeneric(), "Invalid frame size");
		int compressedSize = (int) frameSize;
		long decodedSize = Zstd.getFrameContentSize(src, 0, compressedSize);
		if (decodedSize > Integer.MAX_VALUE - 8L) throw new ZstdException(Zstd.errGeneric(), "Frame too large");
		int contentSize = (int) decodedSize;
		if (Zstd.isError(decodedSize) || decodedSize < 0)
		{
			// known error at the moment, but not for getErrorName
			if (contentSize == -1)
			{
				throw new ZstdException(contentSize, "Content size is unknown");
			}
			// otherwise let ZstdException get error message itself
			throw new ZstdException(contentSize);
		}
		
		ByteArrayList destination = checkout.getByteArray(0, contentSize);
		return decompress(src, compressedSize, contentSize, destination);
	}
	private static ByteArrayList decompress(byte[] src, int srcSize, int originalSize, ByteArrayList destination) throws ZstdException
	{
		if (originalSize < 0)
		{
			throw new ZstdException(Zstd.errGeneric(), "Original size should not be negative");
		}
		
		// reuse the ZStd native context for a minor speed improvement
		ZstdDecompressCtx ctx = ZSTD_CONTEXT_CACHE.poll();
		if (ctx == null)
		{
			ctx = new ZstdDecompressCtx();
		}
		
		boolean success = false;
		try {
			int size = ctx.decompressByteArray(destination.elements(), 0, destination.size(), src, 0, srcSize);
			if (size != originalSize) destination.size(size);
			success = true;
			return destination;
		} finally {
			if (!success || !ZSTD_CONTEXT_CACHE.offer(ctx)) ctx.close();
		}
	}
	
}
