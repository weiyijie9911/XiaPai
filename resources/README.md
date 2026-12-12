# 姿势素材

20 套临时联调姿势的关键点、口令和场景标签均为本项目手工编写。轮廓在透明背景上按关键点实时绘制。素材未使用第三方人物照片。队员 A 可调整局部点位和口令，尤其要用真机确认人体比例、左右手和遮挡。

编辑 make_poses.py 后运行 `python resources/make_poses.py`，Android 和后端共用 poses/catalog.json。姿势稳定 ID 不应随文案改变。关键点编号采用 MediaPipe Pose Landmarker 的人体左右定义，拍摄使用后置相机。全身和坐姿使用鼻、双肩肘腕髋膝踝，半身使用鼻、双肩肘腕髋。每个点记录局部横纵坐标，ratio 是自然宽高比。

本机模型为 [Google Pose Landmarker Lite](https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task)，SHA-256 为 59929e1d1ee95287735ddd833b19cf4ac46d29bc7afddbbf6753c459690d574a。模型和 MediaPipe 库为第三方组件。模型能力说明见[模型卡](https://storage.googleapis.com/mediapipe-assets/Model%20Card%20BlazePose%20GHUM%203D.pdf)。仪器测试使用 MediaPipe 公共 pose.jpg 样例，未打入应用。
