# syntax=docker/dockerfile:1

FROM node:22-alpine AS deps

WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci

FROM node:22-alpine AS build

WORKDIR /app
COPY --from=deps /app/node_modules ./node_modules
COPY . .

RUN npm run build

# Final image contains only the exported static files
FROM alpine:3.22 AS export

COPY --from=build /app/out /out

# Copy generated files into the mounted volume
CMD ["sh", "-c", "find /srv -mindepth 1 -delete && cp -a /out/. /srv/"]