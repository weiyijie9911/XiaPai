# 虾拍勘景服务

在仓库根目录准备 Python 环境，再启动服务。Python 3.12 已验证。

~~~powershell
py -3 -m venv backend\.venv
backend\.venv\Scripts\python.exe -m pip install -r backend\requirements.txt
.\backend\start-mock.ps1
~~~

用数据线连接一台已授权设备或启动模拟器。脚本绑定 127.0.0.1，并通过 ADB 将设备上的 8000 端口接到此服务。设备较多时使用 `-Serial emulator-5554` 或手机序列号。手机「服务」中使用 `http://127.0.0.1:8000` 并关闭「真实模型」。保持终端打开，Ctrl+C 停止服务。如果本机已有虾拍 v2 服务，脚本会直接接通。也可以手动运行 `adb -s 设备序列号 reverse tcp:8000 tcp:8000`。

默认返回固定示例，照片在进程内解码处理。用 `XIAPAI_MOCK_DELAY` 指定 0 至 60 秒延迟，`XIAPAI_MOCK_ERROR` 可设为 429、502、503 或 504。清空这两个变量并重启即可恢复正常。运行 `python -B -m unittest -v test_smoke` 需以 backend 为当前目录。

真实识图使用单独的 HTTPS 服务地址，手机「服务」中开启「真实模型」并填服务令牌。服务端配置 `XIAPAI_VISION_MODE=qwen`、`XIAPAI_ACCESS_TOKEN`、`DASHSCOPE_API_KEY`、`DASHSCOPE_BASE_URL` 和账户支持的 `XIAPAI_VISION_MODEL`。前三项中，手机只需要服务令牌，且只在本次运行保留。模型密钥只放在后端。请使用有权发送的环境图，云端推理可能计费。服务端在调用模型前摆正图像并重新编码 JPEG，外部供应商的数据处理以实际服务约定为准。

生产部署需要配置 TLS 和请求频率限制。本次只验证了本机服务及真实适配器的替身测试。请求与示例见[接口约定](../docs/勘景接口.md)。
