# Darkroom camera controls and A7 checks

The main build uses the standard Darkroom app ID. Frame 2 uses separate preferences and a separate queue. Keep other builds idle because they share the same DCIM folder. Enable logs in Diagnostics before running the checks below.

## Camera controls

- Left and Right change brand. Up and Down change film. The picker remembers the last row in each brand during the session and restores confirmed choices on relaunch. OK selects the film. Delete at Home opens the exit prompt. Hold Delete at Home for diagnostics.
- Confirming the film starts watching. Wait for Watching on the film menu before shooting. Develop opens the current progress. View Photos browses all developed DRK JPEGs. Up hides the viewer controls and Down restores them. Delete goes back. Only Remove followed by confirmation deletes a developed JPEG.
- Settings saves adjustments, resolution and date imprint by film. Delete returns to the film menu.
- Develop resumes a paused watcher. Delete from the film menu stops watching and returns to the picker. Existing Photos opens the manual JPEG browser. Delete moves up one directory, then returns to automatic development.
- The shutter minimizes the app. Reopening while the session is active returns to the development status or progress screen. A camera reboot or interrupted worker still follows the safety recovery path.
- Delete on development stops watching for new files and lets the active attempt finish. Wait for the menu before changing film. Delete again returns to the picker. Re-enter Develop with the original film to resume pending files. New photos taken while paused can be added via Existing Photos.
- Paused manual work rejoins the automatic queue on resume, so order may differ. The journal stores paths, film IDs, nine adjustments, resolution and date imprint. Keep the card and custom film files unchanged while work is pending.

## A7 verification still needed

1. Set Portra 400 to half resolution and Detail 50. Select another film and change its settings. Return to Portra and verify both values.
2. Confirm the film and wait for Watching. Skip Develop, press the shutter and shoot three JPEGs. Allow for two scans and 15 seconds of camera quiet time. Reopen Darkroom and confirm it returns to progress. During the first image press Delete. Confirm the current output is readable and no further image begins after pause.
3. Switch film and enter Develop. Confirm the pending Portra files do not run. Return to Portra, change a setting and resume. Check the original queued settings in the logs and verify one complete output for each source.
4. Repeat with three manually selected JPEGs. Test Delete during a photo and during the 15-second gap. Check for duplicate or missing outputs, rising memory, worker failures or restarts. Then repeat at full resolution. See [batch memory checks](batch-memory.md).
5. Check viewer navigation, dialog cancellation and the shutter on each screen. Verify the original JPEGs remain untouched. Record any camera restarts, current percentage, film, resolution, source filenames and the corresponding log.
