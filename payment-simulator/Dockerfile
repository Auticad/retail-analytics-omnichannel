# Simulatore di pagamento: un solo file, nessuna dipendenza npm
FROM node:22-alpine
WORKDIR /app
COPY server.mjs .
ENV NODE_ENV=production PORT=8090
USER node
EXPOSE 8090
HEALTHCHECK --interval=10s --timeout=3s CMD wget -qO- http://localhost:8090/health || exit 1
CMD ["node", "server.mjs"]
