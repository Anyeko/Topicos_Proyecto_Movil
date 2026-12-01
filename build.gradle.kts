plugins {
    id("com.android.application") version "8.9.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21" apply false
    // Firebase (notificaciones push): el plugin solo se aplica en app/ si existe app/google-services.json.
    id("com.google.gms.google-services") version "4.4.2" apply false
}
