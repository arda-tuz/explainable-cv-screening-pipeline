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
