# 虾拍 Android 0.3.0 联调版

支持 Android 10 及以上、有后置相机的设备。当前实现单手机竖屏拍摄，成片进入系统相册 Pictures/XiaPai。

1. 安装 APK，打开「虾拍」并允许相机。首页按白色快门可直接拍照。
2. 选择「离线选姿势」，在列表中选择动作。拖动轮廓、双指缩放，或点「缩小」「放大」「复位」。姿态检测在手机本地运行。相机识别到一个人后会显示关键点，位置与动作持续对齐后显示绿色。无人、遮挡或动作偏差时仍可按快门。
3. 试用勘景时先按[后端说明](../backend/README.md)启动服务。点「拍环境勘景」，确认发送此刻的环境照片。默认是本机模拟，可取消或改用离线姿势。建议位置只适用于当前机位，重新构图后点「重新勘景」。
4. 引导时按快门先保存原片。在对比页切换「现场」「引导」「成片」，点「保存三联图」后另存现场图、引导图和横排三联图。返回首页会开始新一轮；「再拍一张」沿用本轮现场和模板。
5. 「辅助」可关闭姿态检测或防俯拍提醒。摄像头、姿态或存储有异常时按画面提示处理。

## 构建

Android Studio 打开此 android 目录。Gradle 使用 JDK 17，SDK 需要 Platform 35、Build Tools 35.0.0 和 Platform Tools。在当前电脑还可使用 PowerShell 命令。

~~~powershell
.\build-with-prepared-tools.cmd :app:testDebugUnitTest
adb devices -l
adb -s emulator-5554 install -r app\build\outputs\apk\debug\app-debug.apk
adb -s emulator-5554 shell am start -n cn.xiapai.viewfinder/.MainActivity
~~~

APK 为单一调试安装包，四种 ABI 已打入。首次构建需要访问 Maven 和 Gradle 仓库。SDK、JDK 路径在本机忽略文件中维护，构建脚本也接受 ANDROID_HOME 和 JAVA_HOME。Android Studio 首次打开自己确认来源的工程时，可在 IDE 中信任当前工程并执行 Sync。命令行构建与模拟器测试均可独立进行。

## 姿态模型对照测试

可用 adb 连接模拟器，构建并安装 androidTest 后用 MediaPipe 公开[人物样例](https://storage.googleapis.com/mediapipe-assets/pose.jpg)检验相同的应用检测函数。测试图片 SHA-256 为 c8a830ed683c0276d713dd5aeda28f415f10cd6291972084a40d0d8b934ed62b。将下载的文件命名为 pose.jpg 放在当前目录外，并替换第一条 push 命令中的文件路径。

~~~powershell
.\build-with-prepared-tools.cmd :app:assembleDebugAndroidTest
adb -s emulator-5554 install -r app\build\outputs\apk\debug\app-debug.apk
adb -s emulator-5554 install -r app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
adb -s emulator-5554 push ..\pose.jpg /data/local/tmp/xiapai-probe.jpg
adb -s emulator-5554 shell run-as cn.xiapai.viewfinder cp /data/local/tmp/xiapai-probe.jpg cache/pose-fixture.jpg
adb -s emulator-5554 shell am instrument -w cn.xiapai.viewfinder.test/cn.xiapai.viewfinder.PoseProbe
~~~

成功输出 positive、blank 和 INSTRUMENTATION_CODE -1。测试 APK 只用于开发。成品使用时只安装 app-debug.apk。
