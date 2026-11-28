# syntax=docker/dockerfile:1
# ECSP dev container image (DEC-DEVENV). Build context = .devcontainer/ only (Dockerfile.dockerignore = "*").
# NOTE: there is intentionally no COPY/ADD of the repository and no ARG/ENV that carries a secret.
# Temurin 21.0.12.1+1 (DEC-STACK), Ubuntu 26.04, amd64 + arm64
ARG TEMURIN_TAG=21.0.12.1_1-jdk-resolute
FROM eclipse-temurin:${TEMURIN_TAG}

ARG DEBIAN_FRONTEND=noninteractive
# = frontend-maven-plugin nodeVersion (2.4) and frontend/.node-version
ARG NODE_VERSION=24.21.0
# = playwright.version of the POM (2.4)
ARG PLAYWRIGHT_VERSION=1.63.0
# optional Codex CLI; Claude Code comes from the devcontainer feature
ARG INSTALL_CODEX=false

ENV LANG=C.UTF-8 LC_ALL=C.UTF-8 TZ=UTC \
    TESSDATA_PREFIX=/usr/share/tesseract-ocr/5/tessdata \
    OMP_THREAD_LIMIT=1 \
    PLAYWRIGHT_BROWSERS_PATH=/home/ubuntu/.cache/ms-playwright

# Tesseract 5.5.0 + tessdata_fast 4.1.0 eng/osd from Ubuntu 26.04; the -dev packages provide the unversioned
# libtesseract.so / libleptonica.so links that JNA and Lept4J look for. Corpus tooling of 18.10: LibreOffice (headless
# conversion), python-docx, img2pdf, poppler-utils (pdffonts, pdftotext, pdftoppm).
RUN set -eux; \
    apt-get update; \
    apt-get install -y --no-install-recommends \
      git curl ca-certificates unzip xz-utils sudo less jq openssh-client \
      tesseract-ocr tesseract-ocr-eng tesseract-ocr-osd libtesseract-dev libleptonica-dev \
      libreoffice-writer-nogui fonts-dejavu fonts-liberation python3 python3-docx img2pdf poppler-utils; \
    rm -rf /var/lib/apt/lists/*; \
    for l in eng osd; do test -f "$TESSDATA_PREFIX/$l.traineddata"; done

# Node from the official tarball, verified against SHASUMS256.txt, architecture aware.
RUN set -eux; \
    arch="$(dpkg --print-architecture)"; case "$arch" in amd64) n=x64;; arm64) n=arm64;; *) exit 1;; esac; \
    curl -fsSLO "https://nodejs.org/dist/v${NODE_VERSION}/node-v${NODE_VERSION}-linux-${n}.tar.xz"; \
    curl -fsSLO "https://nodejs.org/dist/v${NODE_VERSION}/SHASUMS256.txt"; \
    grep " node-v${NODE_VERSION}-linux-${n}.tar.xz\$" SHASUMS256.txt | sha256sum -c -; \
    tar -xJf "node-v${NODE_VERSION}-linux-${n}.tar.xz" -C /usr/local --strip-components=1; \
    rm -f node-v*.tar.xz SHASUMS256.txt

# Playwright: only the OS libraries are baked in (for all three engines: Chromium for the E2E suite, Firefox and WebKit
# for SupportedBrowsersSmokeTest, E2E-94); the browsers themselves are downloaded on first use into a named volume.
RUN npx -y playwright@${PLAYWRIGHT_VERSION} install-deps chromium firefox webkit
# Playwright 1.63 has no WebKit build for Ubuntu 26.04 and runs its Ubuntu 24.04 build, which also needs ICU 74 and
# libxml2.so.2; 26.04 ships ICU 78 and libxml2.so.16. The two Ubuntu 24.04 packages are unpacked into their own library
# directory (other sonames, so nothing of 26.04 is replaced) and checked against their SHA-256.
RUN set -eux; \
    arch="$(dpkg --print-architecture)"; \
    case "$arch" in \
      amd64) triplet=x86_64-linux-gnu; \
             icu=c9a70989678660eed9a1e904c74fa043da8bec8e2036856fc16e31ced79b04f8; \
             xml=c5a065f85c1e6f605741e365e40cad71c3ceb0e85e2791400bd35b8896e12ad1;; \
      arm64) triplet=aarch64-linux-gnu; \
             icu=48f93acf50dcf237a8d58ce366730a28438ce52d3f06d7a2a88b51261dd791f7; \
             xml=a80d5bb7f41abae8cf3bd822672f732bd91eef8f2fabdadec3beab02acd1ca01;; \
      *) exit 1;; \
    esac; \
    tmp="$(mktemp -d)"; cd "$tmp"; \
    base=https://launchpad.net/ubuntu/+archive/primary/+files; \
    curl -fsSL -o icu.deb "$base/libicu74_74.2-1ubuntu3.1_${arch}.deb"; \
    curl -fsSL -o xml.deb "$base/libxml2_2.9.14%2Bdfsg-1.3ubuntu3.10_${arch}.deb"; \
    printf '%s  icu.deb\n%s  xml.deb\n' "$icu" "$xml" | sha256sum -c -; \
    dpkg-deb -x icu.deb root; dpkg-deb -x xml.deb root; \
    mkdir -p /usr/local/lib/webkit-noble; \
    cp -a root/usr/lib/"$triplet"/libicu*.so.74* root/usr/lib/"$triplet"/libxml2.so.2* /usr/local/lib/webkit-noble/; \
    echo /usr/local/lib/webkit-noble > /etc/ld.so.conf.d/webkit-noble.conf; \
    ldconfig; \
    cd /; rm -rf "$tmp"

RUN if [ "$INSTALL_CODEX" = "true" ]; then npm install -g @openai/codex; fi

# Non-root user "ubuntu" (UID/GID 1000, shipped by the noble base). Volume mount points are pre-created with ownership,
# because Docker copies image content and ownership into a new empty named volume.
RUN set -eux; \
    id ubuntu >/dev/null 2>&1 || useradd -m -u 1000 -s /bin/bash ubuntu; \
    echo 'ubuntu ALL=(ALL) NOPASSWD:ALL' > /etc/sudoers.d/ubuntu; chmod 0440 /etc/sudoers.d/ubuntu; \
    mkdir -p /home/ubuntu/.m2 /home/ubuntu/.cache/ms-playwright /home/ubuntu/.claude /home/ubuntu/.codex; \
    chown -R ubuntu:ubuntu /home/ubuntu

USER ubuntu
WORKDIR /workspaces/ecsp
