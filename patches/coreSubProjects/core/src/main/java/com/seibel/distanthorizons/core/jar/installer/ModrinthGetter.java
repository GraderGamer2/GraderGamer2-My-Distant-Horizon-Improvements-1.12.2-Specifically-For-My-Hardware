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

package com.seibel.distanthorizons.core.jar.installer;

import com.electronwill.nightconfig.core.Config;
import java.net.URL;
import java.util.*;

/** Offline compatibility facade; never fetches release metadata or changelogs. */
public class ModrinthGetter {
    public static final String ModrinthAPI = "";
    public static final String projectID = "distanthorizons";
    public static boolean initted = false;
    public static ArrayList<Config> projectRelease = new ArrayList<>();
    public static Map<String, Config> idToJson = new HashMap<>();
    public static List<String> releaseID = new ArrayList<>();
    public static List<String> mcVersions = new ArrayList<>();
    public static Map<String, String> releaseNames = new HashMap<>();
    public static Map<String, List<String>> mcVerToReleaseID = new HashMap<>();
    public static Map<String, URL> downloadUrl = new HashMap<>();
    public static Map<String, String> changeLogs = new HashMap<>();
    public static boolean init() { initted = false; return false; }
    public static String getLatestIDForVersion(String mcVer) { return null; }
    public static String getLatestNameForVersion(String mcVer) { return null; }
    public static URL getLatestDownloadForVersion(String mcVer) { return null; }
    public static String getLatestShaForVersion(String mcVer) { return null; }
}
