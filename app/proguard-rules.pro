# The libraries bring their own rules: McuMgr keeps its response classes and Jackson, which are
# used by reflection for the device shell and the history download.

# The source is public, so names stay readable in crash reports.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
