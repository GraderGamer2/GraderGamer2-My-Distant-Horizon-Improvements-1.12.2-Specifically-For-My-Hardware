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

import java.io.File;

/** Compatibility-only facade. All releases are managed externally. */
public class SelfUpdater {
    public static boolean deleteOldJarOnJvmShutdown = false;
    public static File newFileLocation;
    public static boolean onStart() { return false; }
    public static boolean updateMod() { return false; }
    public static boolean updateMod(String minecraftVersion, File file) { return false; }
    public static boolean updateStableMod(String minecraftVersion, File file) { return false; }
    public static boolean updateNightlyMod(String minecraftVersion, File file) { return false; }
    public static void onClose() { deleteOldJarOnJvmShutdown = false; newFileLocation = null; }
}
