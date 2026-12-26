**Beta 17:**
* Added: A notice when an action needs local storage that is still loading.
* Added: Automatic migration of local personal frontiers and collections when JourneyMap switches to a world ID folder, with conflicting files archived for manual recovery.
* Fixed: Local personal frontiers and collections from one server could appear on another when switching between servers without MapFrontiers.
* Fixed: Recent changes to local personal frontiers and collections could be lost when disconnecting.
* Fixed: Local personal data could be saved in a shared folder when JourneyMap's world folder was temporarily unavailable.
* Fixed: Existing local personal frontiers and collections could be missing after reconnecting to a server that uses a JourneyMap world ID.

**Beta 16:**
* Fixed: Hover effects and tooltips could trigger at the wrong cursor position on automatically scaled screens.

**Beta 15:**
* Added: Missing frontier chat sending feature to NeoForge.
* Fixed: Dragging in the color picker does not sync correctly upon release.

**Beta 14:**
* Added: Animated markers for vertices and Path points while editing frontiers on the fullscreen map.
* Added: A RealisticNode sponsor banner with a referral link in the Credits tab of the mod settings.
* Fixed: Deleting a vertex or Path point from the fullscreen map's context menu could move a neighboring point to the cursor.

**Beta 13:**
* API - Added: Incremental Path, Vertex, and Chunk geometry editing operations to frontier mutations, allowing small edits without replacing the full shape.
* API - Added: Immediate client-local creation, update, and deletion guarantees for temporary personal frontiers and collections, independent of server support.
* API - Added: Frontier queries by collection on the client and server.
* Added: Toroidal World compatibility for editing, selecting, and displaying Vertex, Path, and Chunk frontiers across world seams.
* Added: A temporary notice in server settings when a local edit is discarded because the server state changed or editing permission was lost.
* Changed: Concurrent collection, shared access, and server settings edits now reject stale client updates instead of overwriting newer server state.
* Fixed: Rapid consecutive edits to frontiers, collections, shared access, or server settings could be reverted or lost when an older server confirmation arrived.
* Fixed: Collection visibility changes from the fullscreen map or frontier list could wait for the server response instead of appearing immediately.
* Fixed: Player names could remain missing or outdated in frontier and collection ownership, copied-from information, shared access, and server settings, including after a Minecraft account username change.
* Fixed: Personal frontiers rejected during server synchronization could remain visible on the client until reconnecting.

**Beta 12:**
* Changed: Significantly improved client performance when creating, editing, selecting, hiding, or updating frontiers and collections, especially very long Path frontiers and collections containing many frontiers.
* Fixed: Collection members could initially keep their individual fill colors while using the collection border color when opening the fullscreen map.
* Fixed: Forge and NeoForge clients crashing during startup due to a mixin error.

**Beta 11:**
* Fixed: Some lists could appear cut off or disappear when using larger GUI scale settings.

**Beta 10:**
* Changed: Dialog Save buttons are now enabled only for effective changes.

**Beta 9:**
* Fixed: The selected editable point marker animation could play much faster than intended.
* Fixed: Some GUI widgets could react to mouse clicks even when hidden, inactive, or clicked outside their bounds.

**Beta 8:**
* Fixed: Very large frontiers could freeze the client when loading or connecting to a world.

**Beta 7:**
* Added: A hint in player name fields indicating that Alt can be used for player autocompletion.
* Changed: Many confirmation dialogs can now be skipped by holding Shift while clicking the action button.
* Fixed: Changing a frontier between personal and global could do nothing when the frontier belonged to a collection.
* Fixed: Legacy banner data could prevent worlds from loading correctly after upgrading from older Minecraft versions.

**Beta 6:**
* Added: Configurable default names, colors, visibility, and Path frontier styles for new frontiers and collections.
* Added: Restore default buttons for individual client settings and default options.
* Added: RGB, HSV, and Hex input modes to color editors.

**Beta 5:**
* Added: Collections can now be shown on maps with their own labels, banners, and visibility settings.
* Changed: Significant performance optimizations were made to the server, client, and network.

**Beta 4:**
* Added: Frontier collections, including grouped sections and per-collection actions in the frontier list.
* Added: HUD now supports a fourth slot and includes Collection by default (Name, Collection, Owner, Banner).
* Added: Temporary personal frontiers can now be created directly from the GUI for session-only use.
* Added: Frontier info paste options now support copying Path style between Path frontiers.
* Changed: Frontier creation from the frontier list now stays in the list unless shape editing is selected.
* Changed: Renamed frontier mode to shape across the GUI and client config for clearer terminology.
* Changed: Replaced the frontier list Type filter with a Shape filter (All, Vertex, Chunk, Path).
* Changed: Improved keyboard navigation across many GUI screens and widgets, including tabs, scroll lists, group settings, the color palette, and the color picker.
* Fixed: Changing frontier info paste options no longer sends unnecessary frontier updates to the server.
* Fixed: OP permission changes from the server only applying after the player disconnected and reconnected.

**Beta 3:**
* Added: More colors to the color palette.
* Changed: Screens can now be closed with the configured inventory key, and settings can also be closed with the configured MapFrontiers settings key.
* Changed: Screens and dialogs now scale and fit their contents more consistently at small window sizes.
* Fixed: Filter reset not saving changes.
* Fixed: Personal frontiers from a previous singleplayer world could be carried over into a newly opened world.

**Beta 2:**
* API - Added: Temporary personal frontiers that exist only for the current session and are not saved, synchronized, or shareable.
* Added: New Path frontier mode for open line-shaped frontiers, including editable points, marker styles, creation presets, and API support.
* Added: Save and cancel buttons to dialogs.
* Changed: Incomplete Vertex frontiers now have a distinct temporary look.
* Changed: Frontier names now support up to 48 characters per line, and the frontier info and list screens were updated to display longer names more cleanly.
* Changed: Frontier labels and banners now use improved shape-aware placement, keeping them better inside the frontier.
* Changed: Selected frontiers now remain highlighted on the fullscreen map even when hidden by visibility settings.
* Changed: Frontier lists now use mode icons to show each frontier mode and shape count more clearly.
* Fixed: Strange behavior of the maximum limit of int text box.

**Beta 1:**
* Added: API available soon.
* Changed: Reorganized the client config file into grouped sections and removed the dependency on ForgeConfigApiPort, so it no longer needs to be installed just for this mod.
* Changed: Existing client configs are now migrated automatically to the new layout, with backup/recovery when the client config file is invalid or unreadable.
* Change: Reduced the number of times frontier changes are written to the file.
* Change: The copy button puts the frontier ID on the clipboard.
* Change: Improved several translations across existing languages. If you notice anything that sounds off, feedback and corrections from native speakers are very welcome.
* Fixed: HUD continues to display with F1.
* Fixed: owned personal frontiers disappear when reconnecting after the server no longer has the mod.
* Fixed: MapFrontiers now fails gracefully when JourneyMap does not initialize its plugin. In-world features are disabled, but the mod no longer breaks.

**To see previous changes, go to the changelog for version 2.7.0-beta.21**
 
**Includes:**
* MapFrontiers API: ${api_version}

**Requirements:**
* ${loadername}: ${loaderversion}
* JourneyMap: ${journeymap_doc_version}
${extra_doc_requirements}
