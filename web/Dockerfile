# Пилотный образ web (W1-5): сборка SPA в Node 22 → раздача nginx:1.27-alpine.
# Конфиг nginx НЕ запечён в образ — монтируется из deploy/nginx/default.conf
# (deploy/docker-compose.yml), чтобы правки прокси не требовали пересборки образа.
# Контекст сборки — каталог web/ (см. compose: context: ../web).

FROM node:22-alpine AS build
WORKDIR /app
# Сначала только манифесты зависимостей — слой npm ci кэшируется между правками исходников
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM nginx:1.27-alpine
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
