"""Fail on removed public JVM descriptors in released Android archives."""
import os
import re
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path


def descriptors(archive):
    with tempfile.TemporaryDirectory() as work:
        with zipfile.ZipFile(archive) as aar:
            jar = aar.extract("classes.jar", work)
        with zipfile.ZipFile(jar) as classes:
            names = [
                name[:-6].replace("/", ".") for name in classes.namelist()
                if name.endswith(".class") and not re.search(r"\$\d|\$\$|\$inlined\$", name)
            ]
        javap = Path(os.environ["JAVA_HOME"]) / "bin" / "javap"
        result = set()
        for start in range(0, len(names), 75):
            output = subprocess.check_output(
                [str(javap), "-protected", "-s", "-classpath", jar, *names[start:start+75]],
                text=True, encoding="utf-8"
            )
            owner = None
            for line in output.splitlines():
                if line.endswith("{"):
                    match = re.match(r"public .*?(?:class|interface) ([^ <]+)", line)
                    owner = match.group(1) if match else None
                    if owner:
                        result.add(owner)
                elif owner and line.startswith(("  public ", "  protected ")):
                    member = line.split("(")[0].rstrip(";").split()[-1]
                    visibility = line.split()[0]
                    kind = "static" if " static " in line else "instance"
                elif owner and line.strip().startswith("descriptor:"):
                    if member.startswith(("access$", "lambda$", "$", "ComposableSingletons")):
                        continue
                    # javap also emits Kotlin internal top-level functions. These two
                    # 1.0.5 renderer implementation details are not public API.
                    if (owner, member) in {
                        ("com.tony.coreui.presentation.components.basescreen.BaseScreenLayersKt",
                         "BaseScreenContentLayer"),
                        ("com.tony.coreui.presentation.components.basescreen.BaseScreenStateResolverKt",
                         "resolveBaseScreenState"),
                    }:
                        continue
                    signature = f"{owner} {kind} {member} {line.split()[-1]}"
                    result.add(f"protected {signature}")
                    if visibility == "public":
                        result.add(f"public {signature}")
        if len(result) < 10:
            raise RuntimeError(f"No usable public API in {archive}")
        return result


if __name__ == "__main__":
    baseline, candidate = map(descriptors, sys.argv[1:])
    removed = sorted(baseline - candidate)
    print(f"JVM ABI: {len(removed)} missing signatures or access levels")
    if removed:
        sys.exit("\n".join(removed))
