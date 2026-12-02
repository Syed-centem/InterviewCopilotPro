FROM node:20-alpine
WORKDIR /app
COPY docs ./docs
COPY web/server.mjs ./web/server.mjs
ENV PORT=8080
EXPOSE 8080
CMD ["node", "web/server.mjs"]
