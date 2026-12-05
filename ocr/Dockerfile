# OCR engine: Tesseract 5 with Ukrainian and English data behind a small Java HTTP wrapper (ADR-025).

FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:resolve -DincludeScope=runtime
COPY src/main ./src/main
RUN mvn -B -q package -Dmaven.test.skip=true -Djacoco.skip=true

# Runtime: Temurin 21 JRE on Ubuntu 24.04 (noble)
FROM eclipse-temurin:21-jre-noble

RUN apt-get update \
    && apt-get install -y --no-install-recommends tesseract-ocr tesseract-ocr-ukr tesseract-ocr-eng poppler-utils \
    && rm -rf /var/lib/apt/lists/* \
    && mkdir -p /opt/ocr \
    && printf 'tesseract=%s\ntessdata=ukr %s, eng %s\npoppler=%s\n' \
        "$(dpkg-query -W -f='${Version}' tesseract-ocr)" \
        "$(dpkg-query -W -f='${Version}' tesseract-ocr-ukr)" \
        "$(dpkg-query -W -f='${Version}' tesseract-ocr-eng)" \
        "$(dpkg-query -W -f='${Version}' poppler-utils)" > /opt/ocr/versions.properties \
    && (userdel -r ubuntu 2>/dev/null || true) \
    && groupadd --gid 1000 ocr && useradd --uid 1000 --gid ocr --no-create-home --shell /usr/sbin/nologin ocr

COPY --from=builder /build/target/ocr-engine.jar /opt/ocr/ocr-engine.jar

ENV OCR_PORT=8090 \
    OMP_THREAD_LIMIT=1 \
    JAVA_TOOL_OPTIONS="-Xmx256m -Xss512k -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Djava.io.tmpdir=/tmp"

USER 1000:1000
EXPOSE 8090

HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
    CMD ["bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/${OCR_PORT:-8090} && printf 'GET /health HTTP/1.0\\r\\n\\r\\n' >&3 && grep -q '\"UP\"' <&3"]

ENTRYPOINT ["java", "-jar", "/opt/ocr/ocr-engine.jar"]
