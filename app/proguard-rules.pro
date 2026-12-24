# Preserve stack trace line numbers for Play Console deobfuscation
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Android components declared in AndroidManifest.xml
-keep class risk.tech.volumebuttons.MainActivity { *; }
-keep class risk.tech.volumebuttons.SplashActivity { *; }
-keep class risk.tech.volumebuttons.VolumePowerAccessibilityService { *; }
-keep class risk.tech.volumebuttons.VolumeMapperTileService { *; }

# Keep Fragments instantiated via FragmentManager / Preference XML
-keep class * extends androidx.fragment.app.Fragment {
    public <init>();
}
-keep class * extends androidx.preference.Preference {
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
