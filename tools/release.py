#!/usr/bin/env python3
"""Create or reuse a local PKCS12 identity, build, and check its Android APK."""
import argparse
import getpass
import os
from pathlib import Path
import shutil
import stat
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
DN = "CN=Hossein Pira,L=New York,ST=New York,C=US"
DEFAULT = Path.home() / ".veloce" / "signing" / "veloce-release.p12"

def run(args, env):
    """Run a command in the repo root, failing on error."""
    subprocess.run([str(x) for x in args], cwd=ROOT, env=env, check=True)

def main():
    """Create/reuse the signing key, build and verify the APK."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--key-only", action="store_true")
    parser.add_argument("--key", type=Path, default=Path(os.environ.get("VELOCE_KEYSTORE",DEFAULT)))
    parser.add_argument("--create", action="store_true", help="Allow a new key only when no key exists")
    args = parser.parse_args()
    key = args.key.expanduser().absolute()
    if not shutil.which("keytool"):
        sys.exit("Install a JDK and add keytool to PATH.")
    if ROOT in key.resolve().parents:
        sys.exit("Choose a private location outside the project.")
    if key.is_symlink():
        sys.exit("Refusing to overwrite or follow a key symlink.")
    if not key.exists() and not args.create:
        sys.exit("No signing key. Use --create only for a new app. Updates require the original key.")
    env = os.environ.copy()
    password = env.get("VELOCE_STORE_PASSWORD")
    if password is None:
        if not sys.stdin.isatty():
            sys.exit("Use a terminal or set VELOCE_STORE_PASSWORD in your private environment.")
        password = getpass.getpass("Signing password: ")
        if not key.exists() and password != getpass.getpass("Confirm password: "):
            sys.exit("The passwords did not match.")
    if len(password) < 6:
        sys.exit("Keytool requires at least six characters.")
    env.update(VELOCE_STORE_PASSWORD=password,VELOCE_KEYSTORE=str(key))
    os.umask(0o077)
    key.parent.mkdir(mode=0o700,parents=True,exist_ok=True)
    spec = ["-storetype","PKCS12","-keystore",key,"-alias","veloce","-storepass:env","VELOCE_STORE_PASSWORD"]
    if not key.exists():
        run(["keytool","-genkeypair","-noprompt","-keyalg","RSA","-keysize","3072",
             "-sigalg","SHA256withRSA","-validity","10950","-dname",DN,
             "-keypass:env","VELOCE_STORE_PASSWORD",*spec],env)
        key.chmod(stat.S_IRUSR|stat.S_IWUSR)
        print("Created",key,"· keep an encrypted offline backup.")
    run(["keytool","-list","-v",*spec],env)
    if args.key_only:
        return
    if not shutil.which("bash"):
        sys.exit("Build on Linux with bash.")
    # Do not expose the password to the Go toolchain or asset download.
    public_env = {k:v for k,v in env.items() if not k.startswith("VELOCE_")}
    run(["bash","build.sh","--native-only"],public_env)
    gradle = ["bash","gradlew"] if (ROOT / "gradlew").is_file() else ["gradle"]
    run([*gradle,"--no-daemon",":app:testDebugUnitTest",":app:assembleRelease"],env)
    apk=ROOT/"app/build/outputs/apk/release/app-release.apk"
    sdk=Path(os.environ["ANDROID_HOME"])
    run([sdk/"build-tools/36.0.0/apksigner","verify","--verbose","--print-certs",apk],public_env)
    print("Signed APK",apk)

if __name__=="__main__":
    main()
