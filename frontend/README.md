# Frontend — Sistema de Gestión Documental (Tecnofilm S.A.C.)

Aplicación SPA desarrollada con Angular `21.2`, Angular Material `21.2`, Chart.js y Vitest.  
Consulta el [README principal](../README.md) para la guía completa de base de datos, variables de entorno y backend.

## Scripts disponibles

```powershell
npm install
npm start                    # Servidor de desarrollo en http://localhost:4200 (proxy /api)
npm run build                # Compilación de producción en dist/tecnofilm-sgd
npm test -- --watch=false    # Suite de pruebas unitarias con Vitest
```

## Proxy de desarrollo

Las peticiones hacia `/api` se redirigen según `proxy.conf.json`. Asegúrate de que el valor de `target` coincida con el host y `SERVER_PORT` configurados en el backend.
