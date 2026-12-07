# R8 is ON for release (minifyEnabled true): it is the only way to strip the
# Compose framework down to the few components this screen uses, and that is
# what takes the APK from ~9 MB to ~1 MB. The keep rules below are what stop it
# from eating the hook entry point and the framework binder along the way.

# The annotation jar is compileOnly and never shipped; the service library is optional.
-dontwarn io.github.libxposed.annotation.**

# The service library references its own AIDL binder stub classes that live in
# the interface artifact; keep the whole binder surface so the settings app can
# always reach the framework (R8 once stripped XposedServiceHelper's call path
# and every switch then reported "module not active").
-keep class io.github.libxposed.service.** { *; }
-dontwarn io.github.libxposed.service.**

# Hook entry point: the LSPosed framework loads it by name from java_init.list.
-keep class app.bluetoothtransferunlock.ModuleEntry { *; }
# The module's own classes stay unrenamed: the hook bodies resolve their targets
# by name inside other packages, and a rename here would break the logging and
# state plumbing that runs in the hooked process.
-keep class app.bluetoothtransferunlock.** { *; }

# The entry list names ModuleEntry; keep it accurate if anything is ever renamed.
-adaptresourcefilecontents META-INF/xposed/java_init.list


