# Help test WatchLink

If you have an Android phone and a Windows laptop, start with the [build guide](BUILD.md). Use a trusted network and a small file with no personal information.

| Try this | What to check |
| --- | --- |
| Decline a pairing request | The phone cannot receive queued files. |
| Approve a fresh request | A sample file arrives intact in both directions. |
| Pause a transfer and resume it | The completed copy matches the original. |
| Queue 12 files and pause one. Interrupt Wi-Fi during a different file, then reconnect and retry. | The paused file stays paused. Each finished file appears once. Compare the received files with the originals. |
| Disconnect and pair another phone | The new phone cannot receive the previous phone’s files. |
| Rename a command | The new phrase works and the old one stops working. |

To check the copy, make both files available on the same device and open [Transfer Check](https://github.com/Victorngozi111/transfer-check). Compare them locally. Record the first differing byte if they don't match. Keep the files private.

[Report a problem](https://github.com/Victorngozi111/watchlink/issues/new?template=bug.yml) with the smallest set of steps that reproduces it. Check existing reports first. Never post private files, credentials or network details.

For a code change, explain the behaviour you changed and include a test where possible. Run `npm test` from `desktop` after setup. Say which devices you tried and which checks you could not run. The automated Android check covers command matching only.
