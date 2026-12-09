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

/** Offline compatibility facade; no GitLab API calls, including construction. */
public class GitlabGetter {
    public static GitlabGetter INSTANCE = new GitlabGetter();
    public static final String GitlabApi = "";
    public final String projectID;
    public final String GitProjID;
    public ArrayList<Config> projectPipelines = new ArrayList<>();
    public GitlabGetter() { this("18204078"); }
    public GitlabGetter(String projectID) { this.projectID = projectID; this.GitProjID = ""; }
    public Config getCommitInfo(String commit) { return Config.inMemory(); }
    public ArrayList<Config> getPipelineInfo(Number pipeline) { return new ArrayList<>(); }
    public Map<String, URL> getDownloads(Number pipelineID) { return new HashMap<>(); }
    public static void main(String[] args) { }
    public static URL getLatestForVersion(String mcVer) { return null; }
}
