# Stage 1: build dell'app Angular con Node (serve solo a compilare)
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
# npm ci: installa esattamente le versioni del package-lock.json (build ripetibile)
RUN npm ci
COPY . .
RUN npx ng build --configuration production

# Stage 2: i file statici (HTML, JS, CSS) serviti da nginx. Niente Node in produzione.
FROM nginx:1.29-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/minibank-web/browser /usr/share/nginx/html
EXPOSE 80
