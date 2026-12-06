// 温言引擎：把 engine/build-android-opt/wenyan-engine 当成一份 jniLib 打进安装包。
// Android 10 之后 App 私有目录不许 exec，只有 nativeLibraryDir 里的东西能执行，
// 所以二进制改名叫 libwenyan_engine.so，App 里用 EngineManager 起它。
val wenyanEngineSource = rootProject.file("../engine/build-android-opt/wenyan-engine")

val copyWenyanEngine by tasks.registering(Copy::class) {
    onlyIf { wenyanEngineSource.isFile }
    from(wenyanEngineSource)
    rename { "libwenyan_engine.so" }
    into(layout.buildDirectory.dir("generated/wenyan-jniLibs/arm64-v8a"))
}

tasks.named("preBuild").configure { dependsOn(copyWenyanEngine) }
