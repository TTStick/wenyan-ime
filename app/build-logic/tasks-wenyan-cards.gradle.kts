// 内置风格卡：直接拷 engine/styles/*.json 进 assets，App 里只读这一份。
// 以前 Kotlin 里手写了一遍、JSON 里又一份，两边要手动同步，改一边就漂。
val wenyanStylesDir = rootProject.file("../engine/styles")

val copyWenyanCards by tasks.registering(Sync::class) {
    from(wenyanStylesDir) {
        include("*.json")
        into("wenyan")
    }
    into(layout.buildDirectory.dir("generated/wenyan-assets"))
}

tasks.named("preBuild").configure { dependsOn(copyWenyanCards) }
