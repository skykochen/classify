import argparse
import json
import warnings
import sys
import traceback
import os
import io
from PIL import Image

# 禁用颜色输出，防止 ANSI 转义码污染 JSON
os.environ['NO_COLOR'] = '1'
os.environ['ULTRALYTICS_NO_COLOR'] = '1'

# 抑制 PyTorch 和 FutureWarning 警告
warnings.filterwarnings('ignore', category=FutureWarning)
warnings.filterwarnings('ignore', category=UserWarning)


def is_valid_image(path):
    """检查文件是否为有效的图像文件"""
    try:
        if not os.path.exists(path):
            return False, "文件不存在"
        if os.path.getsize(path) == 0:
            return False, "文件为空"
        # 尝试用 PIL 打开验证
        with Image.open(path) as img:
            img.verify()
        return True, None
    except Exception as e:
        return False, str(e)

def main():
    parser = argparse.ArgumentParser(description="YOLO cls inference bridge for Java backend")
    parser.add_argument("--input", required=True, help="Path to JSON file containing list of image paths")
    parser.add_argument("--model", required=True, help="Path to YOLO .pt model")
    args = parser.parse_args()

    # 捕获所有 stdout 输出（防止 ultralytics 的日志污染 JSON）
    old_stdout = sys.stdout
    sys.stdout = io.StringIO()

    try:
        from ultralytics import YOLO

        with open(args.input, "r", encoding="utf-8") as f:
            image_paths = json.load(f)

        try:
            model = YOLO(args.model)
        except Exception as e:
            # 恢复 stdout 并输出错误
            sys.stdout = old_stdout
            error_msg = f"模型加载失败: {str(e)}"
            print(json.dumps({"error": error_msg}, ensure_ascii=False))
            return

        classes = {str(k): v for k, v in model.names.items()}
        results_list = []
        skipped_files = []  # 记录跳过的文件

        if not image_paths:
            # 恢复 stdout 并输出 JSON
            sys.stdout = old_stdout
            print(json.dumps({"classes": classes, "results": results_list, "skipped": skipped_files}, ensure_ascii=False))
            return

        # 过滤掉无效的文件
        valid_paths = []
        for path in image_paths:
            is_valid, error_msg = is_valid_image(path)
            if is_valid:
                valid_paths.append(path)
            else:
                skipped_files.append({"path": path, "reason": error_msg})

        # 逐张处理，单张失败不影响其他
        for img_path in valid_paths:
            try:
                results = model(img_path, verbose=False)
                if isinstance(results, list):
                    r = results[0]
                else:
                    r = results

                probs = r.probs
                cls_id = int(probs.top1)
                conf = float(probs.top1conf)
                name = model.names[cls_id]
                results_list.append({
                    "path": img_path,
                    "class_id": cls_id,
                    "class_name": name,
                    "confidence": conf,
                })
            except Exception as e:
                # 单张图片推理失败，记录并跳过
                skipped_files.append({"path": img_path, "reason": f"推理失败: {str(e)}"})

        # 恢复 stdout 并输出最终结果
        sys.stdout = old_stdout
        print(json.dumps({"classes": classes, "results": results_list, "skipped": skipped_files}, ensure_ascii=False))

    except Exception as e:
        sys.stdout = old_stdout
        error_msg = f"执行错误: {str(e)}\n{traceback.format_exc()}"
        print(json.dumps({"error": error_msg}, ensure_ascii=False))


if __name__ == "__main__":
    main()
