/*
 *    This file is part of the Distant Horizons mod
 *    licensed under the GNU LGPL v3 License.
 *
 *    Copyright (C) 2020 James Seibel
 *
 *    This program is free software: you can redistribute it and/or modify
 *    it under the terms of the GNU Lesser General Public License as published by
 *    the Free Software Foundation, version 3.
 *
 *    This program is distributed in the hope that it will be useful,
 *    but WITHOUT ANY WARRANTY; without even the implied warranty of
 *    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *    GNU Lesser General Public License for more details.
 *
 *    You should have received a copy of the GNU Lesser General Public License
 *    along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.seibel.distanthorizons.core.jar.updater;

import com.seibel.distanthorizons.api.enums.config.EDhApiUpdateBranch;
import com.seibel.distanthorizons.core.config.Config;
import com.seibel.distanthorizons.core.dependencyInjection.SingletonInjector;
import com.seibel.distanthorizons.core.jar.JarUtils;
import com.seibel.distanthorizons.core.jar.ModJarInfo;
import com.seibel.distanthorizons.core.jar.installer.GitlabGetter;
import com.seibel.distanthorizons.core.jar.installer.ModrinthGetter;
import com.seibel.distanthorizons.core.jar.installer.WebDownloader;
import com.seibel.distanthorizons.core.logging.DhLoggerBuilder;
import com.seibel.distanthorizons.core.wrapperInterfaces.IVersionConstants;
import com.seibel.distanthorizons.core.wrapperInterfaces.minecraft.IMinecraftClientWrapper;
import com.seibel.distanthorizons.coreapi.ModInfo;
import com.seibel.distanthorizons.coreapi.util.StringUtil;
import com.seibel.distanthorizons.coreapi.util.jar.DeleteOnUnlock;
import com.seibel.distanthorizons.core.logging.DhLogger;

import java.io.*;
import java.net.URLEncoder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.text.NumberFormat;
import java.util.Collections;
import java.util.Comparator;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Used to update the mod automatically
 *
 * @author coolGi
 */
public class SelfUpdater
{
	private static final DhLogger LOGGER = new DhLoggerBuilder().build();
	
	private static final IMinecraftClientWrapper MC_CLIENT = SingletonInjector.INSTANCE.get(IMinecraftClientWrapper.class);
	private static final IVersionConstants VERSION_CONSTANTS = SingletonInjector.INSTANCE.get(IVersionConstants.class);
	
	private static final String MC_VERSION = VERSION_CONSTANTS.getMinecraftVersion();
	
	/** As we cannot delete(or replace) the jar while the mod is running, we just have this to delete it once the game closes */
	public static boolean deleteOldJarOnJvmShutdown = false;
	
	public static File newFileLocation;
	
	
	/**
	 * Should be called on the game starting.
	 * (After the config has been initialised)
	 *
	 * @return Whether it should open the update ui
	 */
	public static boolean onStart()
	{
		return false; // Managed externally; no runtime update requests.
	}
	private static boolean onStableStart()
	{
		// Some init stuff
		// We use sha1 to check the version as our versioning system is different to the one on modrinth
		if (!ModrinthGetter.init())
		{
			LOGGER.warn("Unable to find any stable builds, auto update will be unavailable.");
			return false;
		}
		if (!ModrinthGetter.mcVersions.contains(MC_VERSION))
		{
			LOGGER.warn("Minecraft version ["+ MC_VERSION +"] is not findable on Modrinth, only findable versions are ["+ StringUtil.join(", ", ModrinthGetter.mcVersions) +"]");
			return false;
		}
		
		try
		{
			newFileLocation = JarUtils.jarFile
				.getParentFile().toPath()
				.resolve("update")
				.resolve(ModInfo.NAME + "-" + ModrinthGetter.getLatestNameForVersion(MC_VERSION) + "-" + MC_VERSION + ".jar")
				.toFile();
		}
		catch (Exception e)
		{
			LOGGER.warn("Unable to get file location to download auto updated file to.", e);
			return false;
		}
		
		String currentJarSha;
		try
		{
			currentJarSha = JarUtils.getFileChecksum(MessageDigest.getInstance("SHA"), JarUtils.jarFile);
		}
		catch (Exception e)
		{
			LOGGER.error("Unable to get existing jar checksum, error: ["+e.getMessage()+"].", e);
			return false;
		}
		
		// Check the sha's of both our stuff
		if (currentJarSha.equals(ModrinthGetter.getLatestShaForVersion(MC_VERSION)))
		{
			LOGGER.info("Distant Horizons already up to date.");
			return false;
		}
		if (JarUtils.jarFile == null)
		{
			LOGGER.warn("Unable to get the Distant Horizons jar file, self updating disabled.");
			return false;
		}
		
		
		LOGGER.info("New version (" + ModrinthGetter.getLatestNameForVersion(MC_VERSION) + ") of Distant Horizons is available");
		if (Config.Client.Advanced.AutoUpdater.enableSilentUpdates.get())
		{
			// Auto-update mod
			updateMod(MC_VERSION, newFileLocation);
			return false;
		}
		else
		{
			LOGGER.info("Download link: " + ModrinthGetter.getLatestDownloadForVersion(MC_VERSION));
		}
		return true;
	}
	private static boolean onNightlyStart()
	{
		LOGGER.info("Checking for Distant Horizons Nightly update...");
		
		if (GitlabGetter.INSTANCE.projectPipelines.size() == 0)
		{
			LOGGER.info("Unable to find any nightly build pipelines, auto update will be unavailable.");
			return false;
		}
		com.electronwill.nightconfig.core.Config pipeline = GitlabGetter.INSTANCE.projectPipelines.get(0);
		
		if (!pipeline.get("ref").equals(ModJarInfo.Git_Branch))
		{
			LOGGER.warn("Latest pipeline was found for branch ["+ pipeline.get("ref") +"], but we are on branch ["+ ModJarInfo.Git_Branch +"].");
			return false;
		}
		
		if (!pipeline.get("status").equals("success"))
		{
			LOGGER.warn("Pipeline for branch ["+ ModJarInfo.Git_Branch +"], pipeline ID ["+ pipeline.get("id") +"], has either failed to build, or is still building.");
			return false;
		}
		
		if (!GitlabGetter.INSTANCE.getDownloads(pipeline.get("id")).containsKey(MC_VERSION))
		{
			LOGGER.warn("Minecraft version ["+ MC_VERSION +"] is not findable on Gitlab, findable versions are ["+ StringUtil.join(", ", GitlabGetter.INSTANCE.getDownloads(pipeline.get("id")).keySet().toArray()) +"].");
			return false;
		}
		
		String latestCommit = pipeline.get("sha");
		try
		{
			newFileLocation = JarUtils.jarFile.getParentFile().toPath().resolve("update").resolve(ModInfo.NAME + "-" + latestCommit + ".jar").toFile();
		}
		catch (Exception e)
		{
			LOGGER.warn("Unable to get file location to download auto updated file to.", e);
			return false;
		}
		
		
		if (ModJarInfo.Git_Commit.equals(latestCommit)) // If we are already on the latest commit, then dont update
		{
			LOGGER.info("Distant Horizons already up to date.");
			return false;
		}
		
		
		LOGGER.info("New version [" + latestCommit + "] of Distant Horizons is available");
		if (Config.Client.Advanced.AutoUpdater.enableSilentUpdates.get())
		{
			// Auto-update mod
			updateMod(MC_VERSION, newFileLocation);
			return false;
		}
		else
		{
			LOGGER.info("Download link: " + GitlabGetter.getLatestForVersion(MC_VERSION));
		}
		return true;
	}
	
	
	
	
	public static boolean updateMod()
	{
		return false; // Managed externally; no runtime update requests.
	}
	public static boolean updateMod(String minecraftVersion, File file)
	{
		return false; // Managed externally; no runtime update requests.
	}
	
	public static boolean updateStableMod(String minecraftVersion, File file)
	{
		return false; // Managed externally; no runtime update requests.
	}
	
	public static boolean updateNightlyMod(String minecraftVersion, File file)
	{
		return false; // Managed externally; no runtime update requests.
	}
	
	
	
	
	
	/**
	 * Should be called when the game is closed.
	 * This is ued to delete the previous file if it is required at the end.
	 */
	public static void onClose()
	{
		// Managed externally; never replace or delete the installed JAR.
	}
	
	private static String convertInputStreamToString(InputStream inputStream)
	{
		try
		{
			byte[] bytes = new byte[inputStream.available()];
			DataInputStream dataInputStream = new DataInputStream(inputStream);
			dataInputStream.readFully(bytes);
			return new String(bytes);
		}
		catch (IOException e)
		{
			return e.getMessage();
		}
	}
	
	
}
