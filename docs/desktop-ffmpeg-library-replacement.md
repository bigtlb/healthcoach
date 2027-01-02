# Replacing the desktop FFmpeg libraries

Each desktop GitHub release includes a version-matched `HealthCoach-<version>-ffmpeg-library-bundle.zip`. It contains the FFmpeg shared libraries used by that release, the FFmpeg 7.1.1 source, the Bytedeco JavaCPP Presets 1.5.12 FFmpeg build inputs, license text, and SHA-256 checksums.

The application checks a per-user folder before loading its bundled FFmpeg libraries. Close HealthCoach before copying replacement files. Copy the complete contents of the matching `runtime/<platform>` folder from the bundle into the appropriate location below, preserving the library filenames:

| Platform | Replacement directory |
| --- | --- |
| Windows x64 | `%LOCALAPPDATA%\HealthCoach\ffmpeg\windows-x86_64` |
| Linux x64 | `$XDG_DATA_HOME/healthcoach/ffmpeg/linux-x86_64`, or `~/.local/share/healthcoach/ffmpeg/linux-x86_64` when `XDG_DATA_HOME` is unset |
| macOS Apple silicon | `~/Library/Application Support/HealthCoach/ffmpeg/macosx-arm64` |

You can use a different directory by setting `HEALTHCOACH_FFMPEG_DIR` to the directory containing the shared libraries. That variable takes precedence over the standard location. On Flatpak, use the app's writable data directory from `XDG_DATA_HOME`, or set `HEALTHCOACH_FFMPEG_DIR` to another path the sandbox can access.

To test a modified build, replace the **complete** shared-library set, then start HealthCoach and scan a barcode. Startup records the selected override directory in `healthcoach.log` under `DesktopNativeLibraries`. If the set is incomplete, the app logs the missing FFmpeg modules and uses the bundled libraries instead. An incompatible or unloadable replacement is reported as a startup error; remove the replacement files and restart to return to the bundled versions.

Use a build compatible with the FFmpeg 7.1.1 ABI and the same operating system/architecture as the application. Do not mix libraries from different FFmpeg builds or copy the `libjni*` JavaCPP binding libraries. The application loads the replacement directory ahead of its bundled FFmpeg resources, but retains the bundled JavaCPP bindings. Replacing libraries in per-user data avoids changing signed application bundles and installers.

The bundle's `source/` directory contains the pinned source archives and Bytedeco build recipe. The native libraries in `runtime/` are extracted from the exact Maven classifier artifacts identified by coordinates and SHA-256 in `BUILD-INFO.txt`. The complete LGPL text is included as `licenses/FFmpeg-COPYING.LGPLv2.1`.