# Terminale POS simulato: moduli di Node.js, nessuna dipendenza npm
FROM node:22-alpine
WORKDIR /app
COPY contract.mjs terminal.mjs server.mjs ./
COPY public ./public
ENV NODE_ENV=production PORT=8091
USER node
EXPOSE 8091
HEALTHCHECK --interval=10s --timeout=3s CMD wget -qO- http://localhost:8091/health || exit 1
CMD ["node", "server.mjs"]
