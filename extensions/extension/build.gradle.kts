extension {
    name = "extensions/extension.rve"
}

android {
    namespace = "app.revanced.extension"

    defaultConfig {
        // The extension is merged into YouTube, whose minSdk is 28.
        minSdk = 28
    }
}
