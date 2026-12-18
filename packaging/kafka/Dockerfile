FROM apache/kafka@sha256:833b867a9585a141da455dc2b57431c65cbccb27f11c91f694444cca9f777e0f
USER root
RUN --mount=type=tmpfs,target=/var/log --mount=type=bind,source=brotli-libs-1.2.1-r0.apk,target=/tmp/brotli-libs-1.2.1-r0.apk \
    cd /tmp && echo 'f802b9d5a329c216f02e73607cb8f662c434767e41686367ac0afcf6d0d45d64  brotli-libs-1.2.1-r0.apk' | sha256sum -c - && \
    apk --no-network verify brotli-libs-1.2.1-r0.apk && \
    apk --no-network --repositories-file /dev/null --no-cache add /tmp/brotli-libs-1.2.1-r0.apk && \
    apk info -v | grep -Fx 'brotli-libs-1.2.1-r0'
COPY LICENSE.brotli /opt/kafka/licenses/eventguard-brotli-LICENSE
USER appuser
