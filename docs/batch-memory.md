# A7 manual batch memory test

Status pending on camera. The four [Prism baseline runs](performance.md#prism-baseline-and-remaining-work)
were separate one-photo jobs. This test exercises one queue with multiple files.

## Setup

Use the installed Prism build e3ed0e8 or the integrated Darkroom build. Stop
watching in every installed copy. Enable diagnostic logs by holding Delete on
Home if needed. Standard Darkroom defaults to logging off. Leave shorter pauses
and row reuse off. Use a charged battery and check card space. Keep the originals
and earlier outputs. Select distinct original 6000×4000 JPEGs, including a large
detailed image, rather than existing DRK outputs. Avoid shooting during the run.

## Sequence

1. Start one manual batch of three photos with Portra 400, HALF, Detail 50,
   no imprint. This covers the settings associated with an earlier restart.
2. If all three pass, process five photos together at FULL with Portra 400.
   Include the first three for comparison. Leave the app running between jobs.
3. If stable, repeat a five-photo FULL batch with Tri-X 400 as a control.
   An optional longer run can use ten Portra photos once the shorter runs pass.

Keep the normal 15-second inter-photo delay. The capture quiet period and
per-photo cooling pauses also remain active. Allow the camera to cool if warm.
Stop on a temperature warning, unexpected restart, memory warning or repeated
stall. Preserve the last log before trying another run. Record the last visible
percentage, file and whether the app exited or the camera rebooted.

## What to verify

* Check the newest Lxxxxxxx.TXT under Darkroom/LOGS for each batch.
  MANUAL START photos=N should match the selection. For a clean run expect N
  BEGIN, PROFILE and SUCCESS entries, distinct output paths, and MANUAL END
  cancelled=false failures=0. Check that every output opens at the expected
  size (4243×2828 HALF or 6000×4000 FULL for these landscape files).
* Compare java_free_kib and native_kib at Worker memory check across photos
  and at corresponding early stages. Logs 37–40 began at 21,534–21,542 KiB
  Java headroom and 4,947 KiB native allocated. These are reference readings,
  not pass thresholds. Flag sustained drift, especially for similar inputs.
* Watch for FAIL, INTERRUPTED, memory precautions, missing results, timeouts,
  missing outputs or an unexpected end of log. A truncated log alone does
  not identify the cause. Save even an incomplete log and note any camera event.

## Isolation and limits

DevelopQueue checks memory before launching each job. DevelopWorkerService
runs in :develop and checks again. WorkerClient and WorkerCompletion require
both a result and observed worker death before reporting success. This releases
the worker heap. It does not reset the parent app or camera system. Early stage
memory samples (through 9%) cannot establish peak or system-wide memory use.
If drift or restarts recur, collect parent and system memory before and after
each worker, plus worker PID and exit status, in a separate diagnostic build.
