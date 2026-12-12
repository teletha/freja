const root = {
	"docs": [],
	"modules": [],
	"packages": [
		"laevatain.action",
		"laevatain.action.ui",
		"laevatain.util",
		"laevatain",
		"laevatain.task",
		"laevatain.composite",
		"laevatain.component",
		"laevatain.api",
		"laevatain.preference",
		"freja.action",
		"freja.util",
		"freja.mpv",
		"freja.terminal",
		"freja.terminal.ui",
		"freja",
		"freja.showcase",
		"freja.file",
		"freja.file.ui",
		"freja.task.ui",
		"freja.setting",
		"freja.setting.ui",
		"freja.media.scan",
		"freja.media",
		"freja.media.ui",
		"freja.media.store",
		"freja.sync",
		"freja.sync.ui",
		"freja.launcher"
	],
	"types": [
		{
			"name": "ActionBindings",
			"packageName": "laevatain.action",
			"type": "Class"
		},
		{
			"name": "ActionScope",
			"packageName": "laevatain.action",
			"type": "Functional"
		},
		{
			"name": "ActionPresentation",
			"packageName": "laevatain.action",
			"type": "Class"
		},
		{
			"name": "ActionRegistry",
			"packageName": "laevatain.action",
			"type": "Class"
		},
		{
			"name": "ActionDefinition",
			"packageName": "laevatain.action",
			"type": "Interface"
		},
		{
			"name": "ShortcutSettings",
			"packageName": "laevatain.action",
			"type": "Class"
		},
		{
			"name": "ShortcutSettings.Conflict",
			"packageName": "laevatain.action",
			"type": "Record"
		},
		{
			"name": "ShortcutPanel",
			"packageName": "laevatain.action.ui",
			"type": "Class"
		},
		{
			"name": "AutoFont",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "InspectorSupport",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "Ime",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "ThemedColor",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "Colors",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "CheckThreadViolationRepaintManager",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "Language",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "Language.Supported",
			"packageName": "laevatain.util",
			"type": "Record"
		},
		{
			"name": "ARXTextBinding",
			"packageName": "laevatain",
			"type": "Class"
		},
		{
			"name": "TaskProgress",
			"packageName": "laevatain.task",
			"type": "Record"
		},
		{
			"name": "Task",
			"packageName": "laevatain.task",
			"type": "Class"
		},
		{
			"name": "Task.Subscription",
			"packageName": "laevatain.task",
			"type": "Functional"
		},
		{
			"name": "Task.VoidBody",
			"packageName": "laevatain.task",
			"type": "Functional"
		},
		{
			"name": "Task.Body",
			"packageName": "laevatain.task",
			"type": "Functional"
		},
		{
			"name": "VirtualThreadPool",
			"packageName": "laevatain.task",
			"type": "Class"
		},
		{
			"name": "TaskGroup",
			"packageName": "laevatain.task",
			"type": "Class"
		},
		{
			"name": "TaskRegistry",
			"packageName": "laevatain.task",
			"type": "Class"
		},
		{
			"name": "TaskState",
			"packageName": "laevatain.task",
			"type": "Enum"
		},
		{
			"name": "TaskContext",
			"packageName": "laevatain.task",
			"type": "Interface"
		},
		{
			"name": "ARXSettingsPane",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSettingsPane.Section",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSettingsPane.Block",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSettingsPane.Card",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSettingsPane.Row",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSettingsPane.Text",
			"packageName": "laevatain.composite",
			"type": "Record"
		},
		{
			"name": "PreferenceControls",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSectionListPanel",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXNavList",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXNavList.Row",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSectionHeader",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXCheckBox",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXTabPanel",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXFlexPanel",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXSearchField",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXPanel",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXRadioButtonMenuItem",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXMenuItem",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXDivider",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXFileChooser",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXFileChooser.ChooserLocations",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXComboBox",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXSpinner",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXCheckBoxUI",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXTable",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXDialog",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXContextMenu",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXContextMenu.RadioEntry",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXContextMenu.CheckEntry",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXContextMenu.MenuEntry",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXContextMenu.Entry",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXTextField",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXCheckBoxMenuItem",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXList",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXTextArea",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXMultiComboBox",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXToggleButton",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXToggle",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXToast",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXToast.Severity",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXToast.Display",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXToast.Corner",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXButton",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXButton.Variant",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXWrapLabel",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXSplitPane",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXLayer",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXLayer.Easing",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXLayer.Shadow",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXMenu",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXPopup",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXPopup.Animation",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXPopup.Shadow",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXPopup.Side",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXScrollPane",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXLabel",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "SizeHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "ContextMenuHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "ContextMenuHelper.Definition",
			"packageName": "laevatain.api",
			"type": "Class"
		},
		{
			"name": "ContextMenuHelper.MenuSet",
			"packageName": "laevatain.api",
			"type": "Class"
		},
		{
			"name": "TextHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "DisableHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "ButtonHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "ActionHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "LabelHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "ComponentHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "ContainerHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "LayoutHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "StyleHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "InteractionHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "Theme",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Theme.Key",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Theme.Preview",
			"packageName": "laevatain.preference",
			"type": "Record"
		},
		{
			"name": "Theme.ThemeInfo",
			"packageName": "laevatain.preference",
			"type": "Record"
		},
		{
			"name": "ThemeSettings",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Icons",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Preferences",
			"packageName": "laevatain.preference",
			"type": "AbstractClass"
		},
		{
			"name": "Preferences.ComparablePreference",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Preferences.DoublePreference",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Preferences.LongPreference",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Preferences.IntPreference",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Preferences.Preference",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Labeled",
			"packageName": "laevatain.preference",
			"type": "Functional"
		},
		{
			"name": "FrejaActions",
			"packageName": "freja.action",
			"type": "Class"
		},
		{
			"name": "ActionCategory",
			"packageName": "freja.action",
			"type": "Enum"
		},
		{
			"name": "ActionId",
			"packageName": "freja.action",
			"type": "Enum"
		},
		{
			"name": "ActionSurface",
			"packageName": "freja.action",
			"type": "Enum"
		},
		{
			"name": "PicasaTags",
			"packageName": "freja.util",
			"type": "Class"
		},
		{
			"name": "FileIcons",
			"packageName": "freja.util",
			"type": "Class"
		},
		{
			"name": "VideoThumbnailSettings",
			"packageName": "freja.util",
			"type": "Class"
		},
		{
			"name": "SmartTags",
			"packageName": "freja.util",
			"type": "Class"
		},
		{
			"name": "PathUtil",
			"packageName": "freja.util",
			"type": "Class"
		},
		{
			"name": "SizeFormat",
			"packageName": "freja.util",
			"type": "Class"
		},
		{
			"name": "ArchiveSettings",
			"packageName": "freja.util",
			"type": "Class"
		},
		{
			"name": "ImageTransforms",
			"packageName": "freja.util",
			"type": "Class"
		},
		{
			"name": "Mpv",
			"packageName": "freja.mpv",
			"type": "Class"
		},
		{
			"name": "Mpv.MpvException",
			"packageName": "freja.mpv",
			"type": "Exception"
		},
		{
			"name": "Mpv.Chapter",
			"packageName": "freja.mpv",
			"type": "Record"
		},
		{
			"name": "MpvNative",
			"packageName": "freja.mpv",
			"type": "Class"
		},
		{
			"name": "MpvNative.UnavailableException",
			"packageName": "freja.mpv",
			"type": "Exception"
		},
		{
			"name": "TerminalFrame",
			"packageName": "freja.terminal",
			"type": "Record"
		},
		{
			"name": "TerminalFrame.Mouse",
			"packageName": "freja.terminal",
			"type": "Record"
		},
		{
			"name": "TerminalFrame.Cell",
			"packageName": "freja.terminal",
			"type": "Record"
		},
		{
			"name": "TerminalFrame.Cursor",
			"packageName": "freja.terminal",
			"type": "Enum"
		},
		{
			"name": "TerminalWindow",
			"packageName": "freja.terminal.ui",
			"type": "Class"
		},
		{
			"name": "ConsoleBackgrounds",
			"packageName": "freja.terminal.ui",
			"type": "Class"
		},
		{
			"name": "ConsolePanel",
			"packageName": "freja.terminal.ui",
			"type": "Class"
		},
		{
			"name": "TerminalFonts",
			"packageName": "freja.terminal.ui",
			"type": "Class"
		},
		{
			"name": "TerminalSession",
			"packageName": "freja.terminal",
			"type": "Class"
		},
		{
			"name": "TerminalSession.Size",
			"packageName": "freja.terminal",
			"type": "Record"
		},
		{
			"name": "TerminalSession.MouseAction",
			"packageName": "freja.terminal",
			"type": "Enum"
		},
		{
			"name": "TerminalSession.MouseButton",
			"packageName": "freja.terminal",
			"type": "Enum"
		},
		{
			"name": "TerminalSession.Key",
			"packageName": "freja.terminal",
			"type": "Enum"
		},
		{
			"name": "TerminalSession.State",
			"packageName": "freja.terminal",
			"type": "Enum"
		},
		{
			"name": "AppIcon",
			"packageName": "freja",
			"type": "Enum"
		},
		{
			"name": "ShowcasePanel",
			"packageName": "freja.showcase",
			"type": "Class"
		},
		{
			"name": "WindowsDisplayMode",
			"packageName": "freja.file",
			"type": "Enum"
		},
		{
			"name": "FileBrowser",
			"packageName": "freja.file",
			"type": "Class"
		},
		{
			"name": "FileBrowser.Callback",
			"packageName": "freja.file",
			"type": "Functional"
		},
		{
			"name": "FileBrowser.Up",
			"packageName": "freja.file",
			"type": "Record"
		},
		{
			"name": "FileBrowser.ArchiveLocation",
			"packageName": "freja.file",
			"type": "Record"
		},
		{
			"name": "FileBrowser.Entry",
			"packageName": "freja.file",
			"type": "Record"
		},
		{
			"name": "FileLocation",
			"packageName": "freja.file",
			"type": "Interface"
		},
		{
			"name": "FileLocation.Home",
			"packageName": "freja.file",
			"type": "Enum"
		},
		{
			"name": "FileLocation.Folder",
			"packageName": "freja.file",
			"type": "Record"
		},
		{
			"name": "WindowsShellExecute",
			"packageName": "freja.file",
			"type": "Class"
		},
		{
			"name": "FileOperations",
			"packageName": "freja.file",
			"type": "Class"
		},
		{
			"name": "FileOperations.DeleteFailureHandler",
			"packageName": "freja.file",
			"type": "Functional"
		},
		{
			"name": "FileOperations.DeleteDecision",
			"packageName": "freja.file",
			"type": "Record"
		},
		{
			"name": "FileOperations.DeleteAction",
			"packageName": "freja.file",
			"type": "Enum"
		},
		{
			"name": "FileOperations.Listener",
			"packageName": "freja.file",
			"type": "Interface"
		},
		{
			"name": "FileClipboard",
			"packageName": "freja.file",
			"type": "Class"
		},
		{
			"name": "WindowsDirectory",
			"packageName": "freja.file",
			"type": "Class"
		},
		{
			"name": "WindowsDirectory.Item",
			"packageName": "freja.file",
			"type": "Record"
		},
		{
			"name": "FileTab",
			"packageName": "freja.file",
			"type": "Class"
		},
		{
			"name": "FileManagerPanel",
			"packageName": "freja.file.ui",
			"type": "Class"
		},
		{
			"name": "FileManagerPanel.Listener",
			"packageName": "freja.file.ui",
			"type": "Functional"
		},
		{
			"name": "FileRename",
			"packageName": "freja.file",
			"type": "Class"
		},
		{
			"name": "FileRename.Preview",
			"packageName": "freja.file",
			"type": "Record"
		},
		{
			"name": "FileRename.Row",
			"packageName": "freja.file",
			"type": "Record"
		},
		{
			"name": "FileRename.Change",
			"packageName": "freja.file",
			"type": "Record"
		},
		{
			"name": "FileRename.Rules",
			"packageName": "freja.file",
			"type": "Record"
		},
		{
			"name": "FileRename.Item",
			"packageName": "freja.file",
			"type": "Record"
		},
		{
			"name": "FileRename.Problem",
			"packageName": "freja.file",
			"type": "Enum"
		},
		{
			"name": "FileRename.Width",
			"packageName": "freja.file",
			"type": "Enum"
		},
		{
			"name": "FileRename.LetterCase",
			"packageName": "freja.file",
			"type": "Enum"
		},
		{
			"name": "FileRename.Scope",
			"packageName": "freja.file",
			"type": "Enum"
		},
		{
			"name": "FileTabs",
			"packageName": "freja.file",
			"type": "Class"
		},
		{
			"name": "FileTabs.Listener",
			"packageName": "freja.file",
			"type": "Functional"
		},
		{
			"name": "MainWindow",
			"packageName": "freja",
			"type": "Class"
		},
		{
			"name": "TasksPanel",
			"packageName": "freja.task.ui",
			"type": "Class"
		},
		{
			"name": "Freja",
			"packageName": "freja",
			"type": "Class"
		},
		{
			"name": "NotificationSettings",
			"packageName": "freja.setting",
			"type": "Class"
		},
		{
			"name": "WindowSettings",
			"packageName": "freja.setting",
			"type": "Class"
		},
		{
			"name": "GitSyncSettings",
			"packageName": "freja.setting",
			"type": "Class"
		},
		{
			"name": "SettingsBackup",
			"packageName": "freja.setting",
			"type": "Class"
		},
		{
			"name": "FileSettings",
			"packageName": "freja.setting",
			"type": "Class"
		},
		{
			"name": "FileSettings.SizeUnit",
			"packageName": "freja.setting",
			"type": "Enum"
		},
		{
			"name": "LauncherSettings",
			"packageName": "freja.setting",
			"type": "Class"
		},
		{
			"name": "LauncherSettings.ScanLocation",
			"packageName": "freja.setting",
			"type": "Record"
		},
		{
			"name": "LauncherSettings.Modifier",
			"packageName": "freja.setting",
			"type": "Enum"
		},
		{
			"name": "FavoriteFolders",
			"packageName": "freja.setting",
			"type": "Class"
		},
		{
			"name": "SettingsPanel",
			"packageName": "freja.setting.ui",
			"type": "Class"
		},
		{
			"name": "SettingsPanel.Listener",
			"packageName": "freja.setting.ui",
			"type": "Interface"
		},
		{
			"name": "ConsoleSettings",
			"packageName": "freja.setting",
			"type": "Class"
		},
		{
			"name": "ConsoleSettings.Position",
			"packageName": "freja.setting",
			"type": "Enum"
		},
		{
			"name": "ConsoleSettings.Fit",
			"packageName": "freja.setting",
			"type": "Enum"
		},
		{
			"name": "DanbooruSettings",
			"packageName": "freja.setting",
			"type": "Class"
		},
		{
			"name": "DanbooruSettings.Queued",
			"packageName": "freja.setting",
			"type": "Record"
		},
		{
			"name": "FileTabsSettings",
			"packageName": "freja.setting",
			"type": "Class"
		},
		{
			"name": "AppIconSettings",
			"packageName": "freja.setting",
			"type": "Class"
		},
		{
			"name": "LibraryScanner",
			"packageName": "freja.media.scan",
			"type": "Class"
		},
		{
			"name": "LibraryScanner.Listener",
			"packageName": "freja.media.scan",
			"type": "Interface"
		},
		{
			"name": "LibraryScanner.State",
			"packageName": "freja.media.scan",
			"type": "Record"
		},
		{
			"name": "LibraryStats",
			"packageName": "freja.media",
			"type": "Record"
		},
		{
			"name": "PhotoFilter",
			"packageName": "freja.media",
			"type": "Record"
		},
		{
			"name": "PhotoFilter.SortOrder",
			"packageName": "freja.media",
			"type": "Enum"
		},
		{
			"name": "Folder",
			"packageName": "freja.media",
			"type": "Record"
		},
		{
			"name": "Tag",
			"packageName": "freja.media",
			"type": "Record"
		},
		{
			"name": "PhotoInspector",
			"packageName": "freja.media.ui",
			"type": "Class"
		},
		{
			"name": "PhotoInspector.Listener",
			"packageName": "freja.media.ui",
			"type": "Interface"
		},
		{
			"name": "TagPicker",
			"packageName": "freja.media.ui",
			"type": "Class"
		},
		{
			"name": "ViewerWindow",
			"packageName": "freja.media.ui",
			"type": "Class"
		},
		{
			"name": "ViewerWindow.PhotoLoader",
			"packageName": "freja.media.ui",
			"type": "Functional"
		},
		{
			"name": "PhotoGrid",
			"packageName": "freja.media.ui",
			"type": "Class"
		},
		{
			"name": "PhotoGrid.SortOrderListener",
			"packageName": "freja.media.ui",
			"type": "Functional"
		},
		{
			"name": "PhotoGrid.GroupMode",
			"packageName": "freja.media.ui",
			"type": "Enum"
		},
		{
			"name": "FolderList",
			"packageName": "freja.media.ui",
			"type": "Class"
		},
		{
			"name": "ScanFoldersDialog",
			"packageName": "freja.media.ui",
			"type": "Class"
		},
		{
			"name": "ScanFoldersDialog.Listener",
			"packageName": "freja.media.ui",
			"type": "Interface"
		},
		{
			"name": "TagManager",
			"packageName": "freja.media.ui",
			"type": "Class"
		},
		{
			"name": "ViewerListener",
			"packageName": "freja.media.ui",
			"type": "Functional"
		},
		{
			"name": "ThumbnailCache",
			"packageName": "freja.media.ui",
			"type": "Class"
		},
		{
			"name": "DanbooruDialog",
			"packageName": "freja.media.ui",
			"type": "Class"
		},
		{
			"name": "DanbooruDialog.Request",
			"packageName": "freja.media.ui",
			"type": "Record"
		},
		{
			"name": "Sidebar",
			"packageName": "freja.media.ui",
			"type": "Class"
		},
		{
			"name": "Sidebar.Listener",
			"packageName": "freja.media.ui",
			"type": "Interface"
		},
		{
			"name": "Sidebar.Mode",
			"packageName": "freja.media.ui",
			"type": "Enum"
		},
		{
			"name": "Photo",
			"packageName": "freja.media",
			"type": "Record"
		},
		{
			"name": "PhotoImporter",
			"packageName": "freja.media.store",
			"type": "Class"
		},
		{
			"name": "PhotoImporter.AnalyzedPhoto",
			"packageName": "freja.media.store",
			"type": "Record"
		},
		{
			"name": "ImageHashes",
			"packageName": "freja.media.store",
			"type": "Class"
		},
		{
			"name": "Exif",
			"packageName": "freja.media.store",
			"type": "Class"
		},
		{
			"name": "Exif.Data",
			"packageName": "freja.media.store",
			"type": "Record"
		},
		{
			"name": "VideoImporter",
			"packageName": "freja.media.store",
			"type": "Class"
		},
		{
			"name": "Archives",
			"packageName": "freja.media.store",
			"type": "Class"
		},
		{
			"name": "Archives.Entry",
			"packageName": "freja.media.store",
			"type": "Record"
		},
		{
			"name": "LibraryTasks",
			"packageName": "freja.media.store",
			"type": "Class"
		},
		{
			"name": "LibraryTasks.DeleteResult",
			"packageName": "freja.media.store",
			"type": "Record"
		},
		{
			"name": "Library",
			"packageName": "freja.media.store",
			"type": "Class"
		},
		{
			"name": "Library.PhotoSave",
			"packageName": "freja.media.store",
			"type": "Record"
		},
		{
			"name": "Library.LibraryException",
			"packageName": "freja.media.store",
			"type": "Exception"
		},
		{
			"name": "Library.FileStamp",
			"packageName": "freja.media.store",
			"type": "Record"
		},
		{
			"name": "Library.Thumbnail",
			"packageName": "freja.media.store",
			"type": "Record"
		},
		{
			"name": "DanbooruImporter",
			"packageName": "freja.media",
			"type": "Class"
		},
		{
			"name": "DanbooruImporter.Post",
			"packageName": "freja.media",
			"type": "Record"
		},
		{
			"name": "DanbooruImporter.Rating",
			"packageName": "freja.media",
			"type": "Enum"
		},
		{
			"name": "GitSyncService",
			"packageName": "freja.sync",
			"type": "Class"
		},
		{
			"name": "GitSyncService.Listener",
			"packageName": "freja.sync",
			"type": "Interface"
		},
		{
			"name": "GitSyncService.RepositoryStatus",
			"packageName": "freja.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncService.RemoteBranch",
			"packageName": "freja.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncService.Report",
			"packageName": "freja.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncService.Outcome",
			"packageName": "freja.sync",
			"type": "Enum"
		},
		{
			"name": "GitSyncService.Result",
			"packageName": "freja.sync",
			"type": "Record"
		},
		{
			"name": "GitManagementPanel",
			"packageName": "freja.sync.ui",
			"type": "Class"
		},
		{
			"name": "GitSyncLog",
			"packageName": "freja.sync",
			"type": "Class"
		},
		{
			"name": "GitSyncEngine",
			"packageName": "freja.sync",
			"type": "Class"
		},
		{
			"name": "GitSyncEngine.Pending",
			"packageName": "freja.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncEngine.Report",
			"packageName": "freja.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncEngine.Result",
			"packageName": "freja.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncEngine.Outcome",
			"packageName": "freja.sync",
			"type": "Enum"
		},
		{
			"name": "GitSyncEngine.Conflict",
			"packageName": "freja.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncEngine.Side",
			"packageName": "freja.sync",
			"type": "Enum"
		},
		{
			"name": "LauncherWindow",
			"packageName": "freja.launcher",
			"type": "Class"
		}
	]
}