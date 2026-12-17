# Keep annotations and inner-class metadata required by Compose, Room, and kotlinx.serialization
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod

# kotlinx.serialization (JSON DTOs for 19115 API & address search)
-dontwarn kotlinx.serialization.**
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class pl.modpady.app.data.remote.**$$serializer { *; }
-keepclassmembers class pl.modpady.app.data.remote.** {
    *** Companion;
}
-keepclasseswithmembers class pl.modpady.app.data.remote.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class pl.modpady.app.data.remote.** { *; }

-keep,includedescriptorclasses class pl.modpady.app.data.backup.**$$serializer { *; }
-keepclassmembers class pl.modpady.app.data.backup.** {
    *** Companion;
}
-keepclasseswithmembers class pl.modpady.app.data.backup.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class pl.modpady.app.data.backup.** { *; }

-keep,includedescriptorclasses class pl.modpady.app.i18n.**$$serializer { *; }
-keepclassmembers class pl.modpady.app.i18n.** {
    *** Companion;
}
-keepclasseswithmembers class pl.modpady.app.i18n.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class pl.modpady.app.i18n.** { *; }

# Room database, generated implementation, DAOs, and entities
-keep class pl.modpady.app.data.local.AppDatabase { *; }
-keep class pl.modpady.app.data.local.AppDatabase_Impl { *; }
-keep class pl.modpady.app.data.local.dao.** { *; }
-keep class pl.modpady.app.data.local.entity.** { *; }

# WorkManager workers (instantiated reflectively by WorkManager)
-keep class pl.modpady.app.worker.SyncWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# BroadcastReceivers & Jetpack Glance AppWidget
-keep class pl.modpady.app.notifications.ReminderReceiver { *; }
-keep class pl.modpady.app.notifications.BootReceiver { *; }
-keep class pl.modpady.app.widget.WasteWidgetReceiver { *; }
-keep class pl.modpady.app.widget.WasteWidget { *; }

# ViewModel reflective constructor
-keep class pl.modpady.app.ui.viewmodel.MainViewModel {
    public <init>(android.app.Application);
}

# OkHttp / Conscrypt / Play Services optional references
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**
-dontwarn com.google.android.gms.**
