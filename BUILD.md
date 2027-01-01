# Android build
SDK platform android-35 (platform-35_r02.zip SHA1 0bb560a90a7a2cbd0dd8348224d518b638fe7949), Build Tools 35.0.0 (build-tools_r35_linux.zip SHA1 2cfaa0bbb2336e9ec18ed3ecea84fa2e2af607bc), both from official Google SDK repository. Compiler Eclipse ECJ 3.40.0 from Maven Central.
Compile Java 8 source with classpath android.jar and dependencies, use aapt2 compile/link for manifest/resources, D8 --min-api 26 --lib android.jar, append DEX files, zipalign, apksigner sign with developer-owned key; do not distribute signing key.
SMBJ com.hierynomus:smbj:0.15.0, org.slf4j:slf4j-api:2.0.18, org.bouncycastle:bcprov-jdk18on:1.86, net.engio:mbassador:1.3.2, com.hierynomus:asn-one:0.6.0. Pinned Maven JAR SHA-256 checked against android-dependencies.sha256 before compiling; BC 1.86 hash verified with Maven Central publication (https://repo.maven.apache.org/maven2/org/bouncycastle/bcprov-jdk18on/1.86/). Only locked JARs are included in compilation and DEX; remove multi-release classes and signature metadata for DEX conversion. License notices retained under THIRD_PARTY.

QR decoding: com.google.zxing:core:3.6.0 (Apache-2.0) Java-only decoder, Android API 26+.
Obtain the exact jar from https://repo.maven.apache.org/maven2/com/google/zxing/core/3.6.0/core-3.6.0.jar
and include in DEPENDENCY_DIR. Published Maven SHA-1 ffda31dc7155305dcde40b000f1d9d44d649e6e3
matched the downloaded artifact; pin SHA-256 in android-dependencies.sha256 is mandatory for building.
The PC QR generator is optional: agent/requirements-qr.txt pins qrcode and Windows-only colorama,
including official PyPI wheel SHA-256. All required notices are in THIRD_PARTY.

SFTP: com.github.mwiede:jsch:2.28.10 (Java 8 base classes; maintained JSch fork).
Download official artifact https://repo.maven.apache.org/maven2/com/github/mwiede/jsch/2.28.10/jsch-2.28.10.jar
and place in the pinned dependency directory. Published Maven SHA-1
4e8ea1b44dd7c7762fdadf8f857617ab7cf70c63 matched the jar; SHA-256 is in android-dependencies.sha256.
The existing BC 1.86 lightweight implementations support Ed25519 and curve25519; no added global JCA provider
or BC/ASN-One version change. Only base classes are included by the existing build process.
The optional independent loopback SSH test uses Paramiko 4.0.0, bcrypt 5.0.0 and PyNaCl 1.6.0 in an
isolated test Python environment with cryptography/cffi. Linux x86_64 test wheel hashes in
tests/requirements-sftp-fixture.txt; these are not app or Agent dependencies.
