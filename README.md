# 图片挑选与自动分类系统 (Image Classify Picker)

基于 **Java + Spring Boot + Vue 3 + Python(YOLO)** 的图片导入、展示、自动推理与手动标签修正工具。支持按标签自动整理文件夹。

---

## 一、项目架构

```
image-classify-picker/
├── backend/                  Spring Boot 3.2 + Java 21 + H2 + Thumbnailator
│   ├── src/main/java/...     Controller / Service / Entity / Repository
│   ├── src/main/resources/
│   │   ├── static/           前端打包产物（直接访问 http://localhost:8080）
│   │   └── python/
│   │       └── inference.py  YOLO cls 推理脚本（Java 通过 ProcessBuilder 调用）
│   └── pom.xml
├── frontend/                 Vue 3 + Vite + Element Plus
│   ├── src/App.vue           主页面（网格展示、标签修改、推理触发）
│   └── package.json
└── data/                     运行时自动生成
    ├── picker-db.*           H2 数据库文件
    └── thumbnails/           缩略图缓存
```

### 核心数据流

1. **导入图片**：输入本地文件夹路径 → 后端递归扫描图片 → 生成 300px 缩略图 → 存入 H2 数据库
2. **加载模型**：输入 `.pt` 模型路径 → 后端调用 Python 脚本读取 `model.names` → 返回类别列表给前端下拉框
3. **自动推理**：后端将未推理图片分批传给 Python → `ultralytics.YLO(model).predict()` → 返回 JSON → 更新数据库 → **自动按预测标签移动文件到子文件夹**
4. **手动修正**：前端 `el-select` 修改标签 → 保存到数据库 → **即时按新标签移动文件到对应子文件夹**
5. **一键整理**：对当前文件夹下全部图片，按 **手动标签优先、预测标签次之** 的原则，统一移动到 `原文件夹/{标签名}/` 下。

---

## 二、环境要求

| 组件 | 版本 | 说明 |
|------|------|------|
| Java | 21+ | JDK（已验证 21.0.8 LTS） |
| Maven | 3.9+ | 构建工具 |
| Node.js | 20+ | 前端运行 |
| Python | 3.9+ | 推理脚本依赖 |
| Python 库 | ultralytics, torch | 运行 YOLO cls 模型必需 |

### 安装 Python 依赖（推理前必须执行）

在指定的 Python 环境中安装：
```bash
# 若使用默认 python
pip install ultralytics torch

# 若使用 conda 环境（如 anylabeling）
conda run -n anylabeling pip install ultralytics torch
```

---

## 三、快速启动

### 方式 A：一键启动（推荐日常验证）

后端 `static/` 目录已包含前端打包产物，打开浏览器直接访问。

```bash
cd backend
mvn package -DskipTests
java -jar target/picker-1.0.0.jar
```

打开浏览器访问：**http://localhost:8080**

### 方式 B：前后端分离开发（开发调试）

**窗口 1 — 启动后端**
```bash
cd backend
mvn spring-boot:run
# 或使用 mvn package -DskipTests && java -jar target/picker-1.0.0.jar
```

**窗口 2 — 启动前端热更新**
```bash
cd frontend
npm install
npm run dev
```

打开浏览器访问：**http://localhost:5173**

> 前端 dev server 已配置跨域，可直接调用 8080 端口后端。

---

## 四、使用流程

### 1. 导入图片
在页面顶部工具栏输入图片文件夹的**绝对路径**，例如：
```
H:/PG-tunnel/jc_classify/喷混
```
点击【导入文件夹】。系统会：
- 递归扫描该文件夹下所有 `.jpg/.jpeg/.png/.gif/.bmp/.webp`
- 在 `data/thumbnails/` 生成缩略图
- 将元数据写入 H2 数据库

### 2. 加载 YOLO 分类模型
在工具栏输入 `.pt` 模型的绝对路径，例如：
```
H:/models/yolov8n-cls.pt
```
点击【加载类别】。如果 Python 环境正确，前端会显示模型所有类别标签（如：喷混、打锚杆、立架…）。

### 3. 自动推理
点击【开始推理】。系统会对当前导入文件夹中**尚未推理**的图片批量调用 YOLO 模型。

推理完成后：
- 每张图片显示预测标签和置信度（如 `预测: 喷混 (98.5%)`）
- 如果用户此前没有手动修改过标签，系统会**自动将该图片移动到 `原文件夹/喷混/` 子文件夹下**

### 4. 手动修正标签
每张图片卡片底部有一个下拉选择框（`el-select`），加载的模型类别会填充其中。
- 选择新标签后自动保存
- 保存的同时**自动将图片移动到对应标签的子文件夹**

### 5. 一键整理
点击【一键整理】，会对当前文件夹下**所有图片**执行统一整理：
- 优先按 **manualLabel（手动标签）**
- 其次按 **predictedLabel（预测标签）**
- 如果两者皆空，归入 **`未分类`** 文件夹

---

## 五、配置文件说明

后端配置文件：`backend/src/main/resources/application.yml`

```yaml
spring:
  datasource:
    url: jdbc:h2:file:${user.dir}/../data/picker-db
    driver-class-name: org.h2.Driver
    username: sa
    password:
  jpa:
    hibernate:
      ddl-auto: update
    show-sql: false
  h2:
    console:
      enabled: true
      path: /h2-console

server:
  port: 8080

app:
  thumbnail-dir: ${user.dir}/../data/thumbnails
  python-script: ${user.dir}/src/main/resources/python/inference.py
  # 指定 Python 解释器路径；若使用 conda 环境建议直接写解释器绝对路径，避免 conda run 在 Windows 子进程中的挂起问题
  python-cmd: D:/acanda/envs/anylabeling/python.exe
```

| 配置项 | 说明 |
|--------|------|
| `spring.datasource.url` | H2 数据库文件存储位置，默认在 `data/picker-db` |
| `server.port` | 后端服务端口，默认 8080 |
| `app.thumbnail-dir` | 缩略图缓存目录 |
| `app.python-script` | Python 推理脚本路径 |
| `app.python-cmd` | Python 启动命令/解释器绝对路径；使用 conda 时推荐直接写 `D:/xxx/envs/anylabeling/python.exe` |

---

## 六、关键 API 一览

| 接口 | 方法 | 说明 |
|------|------|------|
| `/api/images/import` | POST | 导入文件夹图片 |
| `/api/images` | GET | 获取全部图片列表 |
| `/api/images/label` | POST | 修改单张图片标签并可选整理文件 |
| `/api/images/organize` | POST | 对整文件夹执行标签归类整理 |
| `/api/inference/classes` | GET | 获取模型类别列表 |
| `/api/inference/run-folder` | POST | 对指定文件夹下未推理图片批量推理 |

---

## 七、注意事项与已知限制

1. **模型格式**：当前仅支持通过 Python `ultralytics` 加载的 `.pt` 模型。不支持 ONNX/TensorRT。
2. **推理环境**：必须在运行机器上安装 `pip install ultralytics torch`，否则【加载类别】和【开始推理】会报错。
3. **文件操作**：系统会在原导入路径下**移动（非复制）**图片到子文件夹。若原始路径被外部移动，预览会失效。
4. **反斜杠兼容**：Windows 路径在输入时推荐用正斜杠 `/` 或双反斜杠 `\\`，避免转义问题。
5. **缩略图**：前端展示的是 300px 缩略图，点击可放大查看。
6. **conda 环境调用**：为避免 `conda run` 在 Windows 子进程中挂起，配置中直接使用了 conda 环境的 `python.exe` 绝对路径（如 `D:/acanda/envs/anylabeling/python.exe`）。

### 当前测试发现的环境问题（anylabeling 环境）

使用测试模型 `H:/PG-tunnel/temp/temp/weight/CZ_9.pt` 验证结果：
- **加载类别**：成功读取到 9 个中文类别（00.钻炮孔 ~ 08.掌子面清空）
- **实际推理**：在 `anylabeling` 环境中安装 `ultralytics` 后，由于 `torch 2.11.0+cpu` 与环境中已有的 `numpy` / `onnxruntime` 版本存在冲突，导致前向传播时出现 `RuntimeError: DefaultCPUAllocator: not enough memory`。

**修复建议**：
1. 检查 `anylabeling` 环境是否有 NVIDIA GPU 和 CUDA；若有，应安装与 CUDA 版本匹配的 `torch` + `torchvision`（如 `pip install torch torchvision --index-url https://download.pytorch.org/whl/cu121`），而非 CPU 版。
2. 若坚持使用 CPU 推理，建议卸载冲突包后重新安装稳定版：
   ```bash
   conda run -n anylabeling pip uninstall ultralytics torch opencv-python -y
   conda run -n anylabeling pip install torch==2.3.1 torchvision ultralytics
   ```
3. 确保 `numpy` 版本在 `1.21.6 ~ 1.26.4` 之间，与 `onnxruntime` 兼容。

---

## 八、需求中不够明确之处（本次实现的假设）

以下列出用户原始需求中未明确、开发过程中由我做出的技术假设。如需调整请告知：

1. **模型格式**：用户起初只说 "导入 yolo_cls 分类模型"，未说明格式。经确认用户已有 `.pt` 文件且**不愿转换为 ONNX**，因此采用 `Java ProcessBuilder → Python ultralytics` 桥接方案，而非纯 Java 推理库。
2. **模型导入方式**：未说明模型是固定写死在前端还是由用户自选。本次实现为**用户在页面顶部输入 `.pt` 模型绝对路径**，点击【加载类别】验证后使用。
3. **文件操作策略**：未说明是复制还是移动。本次按 **移动（归类整理）** 实现，在原文件夹下创建标签子文件夹并将图片移入。优点是不占双倍空间；缺点是原位置文件消失。
4. **子文件夹扫描**：未说明是否递归。本次默认**递归扫描**导入路径下所有子目录中的图片。
5. **类别来源**：未说明类别标签是写死、从 YAML 读还是用户动态输入。经确认从**模型附带的 classes 信息**读取（`model.names`，等价于 classes.txt / YAML），写死在前端的只有"未分类"兜底逻辑。
6. **部署形态**：未说明是单机桌面工具还是 Web 服务。本次按**单机单用户**设计，使用 H2 文件数据库，无用户认证，适合本地运行。
7. **YOLO 版本兼容**：脚本基于 `ultralytics`，兼容 YOLOv8 / YOLO11 分类模型。若使用旧版 v5（非 ultralytics 分支）的 `.pt`，脚本可能需要微调。
8. **数据导出**：需求未提及是否要将最终标签导出为 Excel/CSV/YOLO 训练格式。当前仅做文件系统层面的归类，如需导出数据集清单可后续扩展。
9. **整理触发时机**：未明确是每次修改标签立刻整理，还是批量手动触发。本次实现为**两者兼备**：修改标签时即时整理单张，并额外提供【一键整理】按钮处理全部。
