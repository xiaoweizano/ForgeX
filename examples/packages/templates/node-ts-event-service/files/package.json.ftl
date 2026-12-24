{
  "name": "${project.artifactId}",
  "version": "${project.version}",
  "private": true,
  "workspaces": [
    "packages/*"
  ],
  "scripts": {
    "build": "npm run build -w ${project.artifactId}-event-bus && npm run build -w ${project.artifactId}-service",
    "test": "npm run build && node --test \"packages/*/dist/**/*.test.js\"",
    "start": "node packages/service/dist/main.js"
  },
  "devDependencies": {
    "@types/node": "22.15.3",
    "typescript": "5.8.3"
  }
}
