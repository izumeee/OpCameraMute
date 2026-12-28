#!/usr/bin/env python3
"""前の版のAABと新しいAABで、drawable・mipmapのリソース番号と中身を比べる。

使い方: tools/release/compare-icon-ids.py <前の版のAAB>... <新しいAAB>

前の版は、更新元になりうるものをすべて渡す（版を飛ばして更新する端末と、廃止した番号の再利用のため）。
どれかの版で画像だった番号が、新しい版で違う名前（画像以外も含む）か違う中身を指しているか、
同じ名前の画像の番号が変わっていれば、終了コード1。
"""

import hashlib
import os
import re
import subprocess
import sys
import tempfile
import zipfile



def find_aapt2():
    if os.environ.get("AAPT2"):
        return os.environ["AAPT2"]
    for sdk in (os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT"),
                "~/Library/Android/sdk", "/opt/homebrew/share/android-commandlinetools"):
        if sdk:
            path = os.path.expanduser(f"{sdk}/build-tools/36.0.0/aapt2")
            if os.path.exists(path):
                return path
    sys.exit("aapt2 が見つかりません。環境変数 AAPT2 で指定してください。")


AAPT2 = find_aapt2()


def aapt2(*args):
    return subprocess.run([AAPT2, *args], check=True, capture_output=True, encoding="utf-8").stdout


class Bundle:
    def __init__(self, aab, work):
        # aapt2はAABを直接読めないため、baseモジュールをproto形式のAPKに詰め直してから変換する。
        proto = os.path.join(work, "proto.apk")
        self.apk = os.path.join(work, "bin.apk")
        with zipfile.ZipFile(aab) as source, zipfile.ZipFile(proto, "w") as target:
            for name in source.namelist():
                if name == "base/manifest/AndroidManifest.xml":
                    target.writestr("AndroidManifest.xml", source.read(name))
                elif name == "base/resources.pb" or name.startswith("base/res/"):
                    target.writestr(name.removeprefix("base/"), source.read(name))
        aapt2("convert", "--output-format", "binary", "-o", self.apk, proto)

        self.names = {}  # 番号 -> 名前
        self.ids = {}  # 名前 -> 番号
        self.values = {}  # 名前 -> [構成と値の行]
        current = None
        for line in aapt2("dump", "resources", self.apk).splitlines():
            header = re.match(r"\s*resource (0x[0-9a-f]{8}) (\S+)", line)
            if header:
                number, current = header.groups()
                self.names[number] = current
                self.ids[current] = number
                self.values[current] = []
            elif re.match(r"\s*(type|Package) ", line):
                current = None
            elif current:
                self.values[current].append(line.strip())
        if not self.names:
            sys.exit(f"リソースを読めません: {aab}")

    def images(self):
        return {number: name for number, name in self.names.items()
                if name.startswith(("drawable/", "mipmap/"))}

    def signature(self, name, seen=()):
        """すべての構成の中身。参照している色・寸法・画像は、番号ではなく参照先の中身にする。"""
        if name in seen:
            return "cycle"
        seen = (*seen, name)

        def expand(text):
            def target(match):
                key = match.group(1)
                key = self.names.get(key, key)
                # テーマ属性はテーマが値を決め、idは名前そのものに意味があるので、どれを参照するかを比べる。
                if match.group(0).startswith("?") or key.startswith("id/"):
                    return f"{match.group(0)[0]}{key}"
                # 参照先の名前や番号が変わっても、中身が同じなら描画は変わらない。
                return f"<{self.signature(key, seen)}>" if key in self.values else match.group(0)

            return re.sub(r"[@?](0x7f[0-9a-f]{6}|[a-z]+/[\w.]+)", target, text)

        parts = []
        for line in self.values[name]:
            file = re.match(r"(\(.*?\)) \(file\) (\S+)", line)
            if not file:
                parts.append(expand(line))
                continue
            config, path = file.groups()
            if path.endswith(".xml"):
                # 行番号はコメントの追加などで変わるが、描画には影響しない。
                tree = re.sub(r" \(line=\d+\)", "", aapt2("dump", "xmltree", "--file", path, self.apk))
                parts.append(config + expand(tree))
            else:
                with zipfile.ZipFile(self.apk) as apk:
                    parts.append(config + hashlib.sha256(apk.read(path)).hexdigest())
        return hashlib.sha256("\n".join(parts).encode()).hexdigest()


def main(paths):
    if len(paths) < 2:
        sys.exit(__doc__)
    with tempfile.TemporaryDirectory() as work:
        bundles = []
        for index, path in enumerate(paths):
            directory = os.path.join(work, str(index))
            os.mkdir(directory)
            bundles.append(Bundle(path, directory))
        *released, new = bundles

        bad = 0
        numbers = set(new.images())
        for old in released:
            numbers |= set(old.images())
        print("番号 | 新しい版 | 判定")
        for number in sorted(numbers):
            name = new.names.get(number)
            problems = []
            used = False
            for path, old in zip(paths, released):
                label = path  # 自分でビルドしたAABはファイル名が同じになるため、パスで見分ける。
                if name in new.images().values():
                    previous = old.ids.get(name)
                    if previous not in (None, number):
                        problems.append(f"NG: {label} では番号が {previous}")
                before = old.images().get(number)
                if before is None:
                    continue
                used = True
                if name is None:
                    continue
                if before != name:
                    problems.append(f"NG: {label} では {before}")
                elif old.signature(before) != new.signature(name):
                    problems.append(f"NG: {label} と中身が違う")
            if name is None:
                unchanged = "使われなくなった番号"
            elif used:
                unchanged = "同じ番号・同じ中身"
            else:
                unchanged = "新しい番号（渡した版では画像に未使用）"
            bad += bool(problems)
            print(number, name or "-", "、".join(problems) or unchanged, sep=" | ")
        print(f"NG {bad}件")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
