# Gson reads and writes the API contracts by reflection: keep their fields and constructors.
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*
# Referral DTOs are also parsed reflectively by Retrofit/Gson. Keeping only data.model/auth is not enough:
# R8 can otherwise rename/remove their JSON fields or generic list signatures in minified release builds.
-keep class com.trazo.android.data.referral.** { *; }
# Community contracts live next to their API: without this Gson cannot build the answers and opening the tab crashes (ClassCastException).
-keep class com.trazo.android.data.community.** { *; }
# Request body declared next to its API: a renamed field would be sent to the server.
-keep class com.trazo.android.data.api.LanguageRequest { *; }
-keep class com.trazo.android.data.model.** { *; }
-keep class com.trazo.android.data.repo.SavedNotes { *; }
-keep class com.trazo.android.auth.** { *; }
-keep class com.trazo.android.data.local.Pending** { *; }
-keep class com.trazo.android.data.local.Cached** { *; }
# Workout drafts are stored as JSON too: without this the list of sets comes back as maps and entering a session crashes.
-keep class com.trazo.android.data.local.DraftSet { *; }
-keep class com.trazo.android.data.local.DraftForm { *; }
-keep class com.trazo.android.data.local.WorkoutDraft { *; }
-keep class com.trazo.android.ui.manual.ManualPlanDraft { *; }
-keep class com.trazo.android.ui.manual.ManualDay { *; }
-keep class com.trazo.android.ui.manual.ManualExercise { *; }
# Retrofit service interfaces are used through proxies.
-keep,allowobfuscation interface com.trazo.android.data.api.*Api
-keep,allowobfuscation interface com.trazo.android.auth.AuthApi
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
# Gson TypeToken subclasses (new TypeToken<List<X>>() {}) need their generic superclass signature at runtime.
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
# Types the app (de)serializes outside the packages above.
-keep class com.trazo.android.diagnostics.ErrorReportBody { *; }
# Push API bodies and the config answer: without this R8 renames/folds their fields and the app crashes (PushClientConfig.usable).
-keep class com.trazo.android.push.PushClientConfig { *; }
-keep class com.trazo.android.push.RegisterDeviceBody { *; }
-keep class com.trazo.android.push.UnregisterDeviceBody { *; }
