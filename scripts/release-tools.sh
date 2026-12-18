#!/usr/bin/env bash
# Provision the unsigned build toolchain in a new directory. Source its env file afterwards.
set -euo pipefail
dest=${1:?Specify a new toolchain directory}
mkdir "$dest"
cd "$dest"
case "$(uname -s)-$(uname -m)" in
  Linux-aarch64)
    os=linux
    sha=8c72816a6b308842d5ed1f13e5826b69c567da4784f7238d7e800efa71fe54b1
    home=jdk ;;
  Darwin-arm64)
    os=mac
    sha=48067f2b7c958ed104a9d8a5749be7d25220b0a356b4d2d1bcfaab3e16ad0b14
    home=jdk/Contents/Home ;;
  *) echo 'Release builds require Linux ARM64 or macOS ARM64' >&2; exit 1 ;;
esac
curl -fsSL --retry 2 "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jdk_aarch64_${os}_hotspot_21.0.13.1_2.tar.gz" -o java.tgz
echo "$sha  java.tgz" | shasum -a 256 -c -
curl -fsSL --retry 2 https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.10/apache-maven-3.9.10-bin.tar.gz -o maven.tgz
echo '4ef617e421695192a3e9a53b3530d803baf31f4269b26f9ab6863452d833da5530a4d04ed08c36490ad0f141b55304bceed58dbf44821153d94ae9abf34d0e1b  maven.tgz' | shasum -a 512 -c -
mkdir jdk maven
tar -xzf java.tgz -C jdk --strip-components 1
tar -xzf maven.tgz -C maven --strip-components 1
{
  printf 'export JAVA_HOME=%q\n' "$PWD/$home"
  printf 'export PATH="$JAVA_HOME/bin":%q:"$PATH"\n' "$PWD/maven/bin"
  echo 'export TZ=UTC JAVA_TOOL_OPTIONS="-Duser.language=en -Duser.country=US -Duser.timezone=UTC -Dfile.encoding=UTF-8"'
} > env
