FROM node:22-bookworm-slim@sha256:be979e5523c76fa4d5ca4ebd3099078f220aa47ec39c48ad5b5df9314debd6eb

ENV HOME=/home/builder \
    CI=true \
    NO_UPDATE_NOTIFIER=1 \
    NPM_CONFIG_UPDATE_NOTIFIER=false \
    NODE_PATH=/opt/zeus/node_modules
ENV PATH="/opt/zeus/node_modules/.bin:${PATH}"

WORKDIR /opt/zeus
COPY package.json package-lock.json ./
RUN npm ci --omit=dev --no-audit --no-fund \
    # This Debian builder uses glibc; Sharp's musl variants are unused here.
    && rm -rf node_modules/@img/*linuxmusl* \
    && npm cache clean --force

RUN mkdir -p /home/builder
WORKDIR /workspace/still-watchface
USER 1000:1000
ENTRYPOINT []
CMD ["bash"]
