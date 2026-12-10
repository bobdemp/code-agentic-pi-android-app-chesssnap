# Offline only: the app requests no INTERNET permission

Reading happens entirely on the device, so the manifest asks for no `INTERNET` permission at all, and the app ships no analytics, crash-reporting SDK or remote configuration. Nothing is uploaded, and no Scan leaves the phone unless its owner shares an Export.

This is a stronger, auditable promise than a privacy policy: it is one line of the manifest and one thing missing from the dependency list. It forecloses a cloud fallback for hard Scans, which was the cheaper route to accuracy, and it means accuracy must come from the on-device Recogniser or from the Correction UI.

## Consequences

- The Play Data Safety declaration becomes "no data collected", and a privacy policy is still required but says nothing happens.
- Photos are held in memory; nothing is written to storage except what the owner sends through the share sheet.
