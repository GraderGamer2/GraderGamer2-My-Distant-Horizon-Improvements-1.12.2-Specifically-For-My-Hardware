package com.seibel.distanthorizons.core.util;

import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.chars.CharArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.shorts.ShortArrayList;

import java.util.ArrayList;

public class ListUtil
{
	/** Create list filled with null up to the size */
	public static <T> ArrayList<T> createEmptyList(int size)
	{
		ArrayList<T> list = new ArrayList<T>();
		for (int i = 0; i < size; i++)
		{
			list.add(null);	
		}
		return list;
	}
	
	
	/**
	 * Unlike {@link LongArrayList#ensureCapacity(int)} this method
	 * will populate the list with zeros up to the given size 
	 * so get and set methods won't cause {@link IndexOutOfBoundsException}'s.
	 */
	public static void clearAndSetSize(LongArrayList arrayList, int size)
	{
		// fastutil 8.2.1 size() delegates to ensureCapacity(), which skips the default empty sentinel.
		if (size > 0 && arrayList.elements().length == 0) arrayList.add((long) 0);
		arrayList.clear();
		arrayList.size(size);
	}
	
	/** @see ListUtil#clearAndSetSize(LongArrayList, int) */
	public static void clearAndSetSize(ShortArrayList arrayList, int size)
	{
		// fastutil 8.2.1 size() delegates to ensureCapacity(), which skips the default empty sentinel.
		if (size > 0 && arrayList.elements().length == 0) arrayList.add((short) 0);
		arrayList.clear();
		arrayList.size(size);
	}
	
	/** @see ListUtil#clearAndSetSize(LongArrayList, int) */
	public static void clearAndSetSize(ByteArrayList arrayList, int size)
	{
		// fastutil 8.2.1 size() delegates to ensureCapacity(), which skips the default empty sentinel.
		if (size > 0 && arrayList.elements().length == 0) arrayList.add((byte) 0);
		arrayList.clear();
		arrayList.size(size);
	}
	
	/** @see ListUtil#clearAndSetSize(LongArrayList, int) */
	public static void clearAndSetSize(CharArrayList arrayList, int size)
	{
		// fastutil 8.2.1 size() delegates to ensureCapacity(), which skips the default empty sentinel.
		if (size > 0 && arrayList.elements().length == 0) arrayList.add((char) 0);
		arrayList.clear();
		arrayList.size(size);
	}
	
	
	
}
