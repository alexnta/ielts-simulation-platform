FROM node:22-alpine AS build
WORKDIR /src
COPY frontend/ielts-web/package.json frontend/ielts-web/package-lock.json ./
RUN npm ci
COPY frontend/ielts-web/ ./
RUN npm run build

FROM nginx:1.27-alpine AS runtime
COPY --from=build /src/dist /usr/share/nginx/html
COPY frontend/ielts-web/nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
