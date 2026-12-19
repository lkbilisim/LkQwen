"""Stage the whole pinned Ultron Python package for Android, not a reimplementation.

The git submodule retains the complete upstream repository (including tests,
Rust, UI, docs and notices). Only OS-specific automatic package discovery is
disabled in the Android Python runtime; original modules remain available.
"""
import argparse
import shutil
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument("source", type=Path)
parser.add_argument("destination", type=Path)
parser.add_argument("--assets", type=Path)
args = parser.parse_args()
src = args.source / "src" / "ultron"
dst = args.destination / "ultron"
assert (src / "agents" / "orchestrator.py").is_file()
if dst.exists():
    shutil.rmtree(dst)
shutil.copytree(src, dst, ignore=shutil.ignore_patterns("__pycache__", "*.pyc"))
# These package initializers register every desktop/cloud backend as a side
# effect of import. Android must register only explicitly supported adapters.
# Leave original modules (including desktop and cloud implementations) intact.
for module in ("agents", "engine", "tools"):
    original = dst / module / "__init__.py"
    original.write_text(
        '# Android adaptation by LodosKent: desktop/cloud auto-discovery disabled.\n'
        '# The original file is preserved in the pinned vendor source repository.\n'
        '"""Android runtime: explicit module imports and registry entries."""\n',
        encoding="utf-8",
    )
if args.assets:
    args.assets.mkdir(parents=True, exist_ok=True)
    for name in ("LICENSE", "NOTICE"):
        shutil.copyfile(args.source / name, args.assets / (name + ".txt"))
    (args.assets / "ANDROID-CHANGES.txt").write_text(
        "OpenUltron c80aa57818102074798c1379539412c5e11f9794; derivative of OpenJarvis.\n"
        "Android adaptations: disable implicit desktop/cloud registration at package "
        "initialization, register Android engine and Android command adapter explicitly.\n"
        "Upstream OrchestratorAgent, ToolExecutor, registries and loop guard remain unchanged.\n"
        "Desktop-only components are retained in the source repository but not enabled on Android.\n",
        encoding="utf-8",
    )
