FROM node:20-bookworm-slim
WORKDIR /app
COPY package.json ./
RUN npm install --omit=dev
COPY server.js ./
COPY public ./public
ENV DATA_DIR=/data PORT=8080
CMD ["node", "server.js"]
