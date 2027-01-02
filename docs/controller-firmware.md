# Controller firmware directories

Controller catalog entries can define `firmwareDirectories` in `controllerOptions.json`:

```json
{
  "type": "Micro:BIT ElecFreak",
  "pluginType": "Jython",
  "firmwareDirectories": [
    {
      "name": "Controller",
      "git": "https://github.com/madhephaestus/carl-the-hexapod.git",
      "directory": "Firmware/Controller",
      "scope": "SHARED"
    },
    {
      "name": "Robot",
      "git": "https://github.com/madhephaestus/carl-the-hexapod.git",
      "directory": "Firmware/Robot",
      "scope": "CONTROLLER"
    }
  ]
}
```

Each entry points directly to a self-contained firmware directory containing `main.py`. `directory` is relative to the Git repository root; use `.` for the root. Absolute paths and parent traversal are rejected.

`pluginType` is a controller-level scripting plugin identifier shared by its firmware set. Python firmware uses `Jython`, matching the scripting engine's plugin name. Older entries that omit this field default to `Jython`. The firmware tab opens folders with the Thonny external-editor plugin, which resolves and launches the editor through `DownloadManager`.

- `SHARED` creates one project-wide folder named after the firmware, such as `Controller`, and generates `controller.json` for all robots. Repeated shared entries must have the same name and Git source.
- `CONTROLLER` creates a folder for each board, such as `Robot 1 Micro-BIT ElecFreak`, and generates that board's `receiver_config.json`. This is the default scope when omitted.

RobotLab buttons use the folder names. Board numbers start at 1 across the project, ordered by robot ID and then the controller order within each robot. Colons in controller types become hyphens for filesystem compatibility. Firmware names must be valid single filename components. Duplicate or conflicting folder names are rejected.

An explicit empty list disables firmware entries for that controller. When the list is omitted, the legacy `firmwareGit` and `firmwareFile` pair is interpreted as a parent directory with `Controller` and `Robot` subdirectories. Micro:BIT ElecFreak entries without either field use the Carl firmware repository shown above. The exporter currently supports Micro:BIT ElecFreak hardware.

Exports remain in the saved project's `Firmware` directory. Existing script edits in matching destination folders are preserved under the template-history rules; generated JSON is refreshed. Previously exported folders with operation-ID names are left in place rather than moved or deleted. Copy any customizations from those folders into the newly named firmware folders before using them.

Each exported folder records its board ownership. If removing or reordering controllers would assign an existing folder to a different board, export stops before modifying firmware. Move the conflicting folders out of `Firmware`, export again, and copy each board's customizations into its newly numbered folder. Keep the ownership marker with its original board's files.

## Thonny downloads

The external-editor catalog contains `thonny.json`. The firmware buttons use this descriptor through `DownloadManager`, rather than requiring Thonny on `PATH`. The catalog uses the official Thonny 4.1.7 portable packages for Linux x64 and Windows x64. This version retains the self-contained Linux archive; newer Linux releases require a system-Python installer. The universal macOS package covers Intel and Apple Silicon; `DownloadManager` expands it into its cache without an administrator installation. Linux ARM uses the official Python wheel in a cache-local virtual environment and requires system Python 3.8 or newer with Tk and venv support. Missing system dependencies are reported rather than installed with administrator privileges.

Each launch uses an isolated Thonny profile with the firmware folder as its working directory and the Files view open. The Python/Jython script editor also exposes the Thonny plugin.
