FROM node:22-alpine AS build
WORKDIR /workspace/admin-ui
COPY admin-ui/package*.json ./
RUN npm ci
COPY admin-ui/ ./
COPY openapi-spec.yaml /workspace/
COPY db/migrations/ /workspace/db/migrations/
COPY strategy-ci/example/ /workspace/strategy-ci/example/
RUN npm test && npm run build

FROM nginx:alpine
COPY admin-ui/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /workspace/admin-ui/dist/ /usr/share/nginx/html/
EXPOSE 80
