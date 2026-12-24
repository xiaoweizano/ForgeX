{
  "name": "${project.artifactId}",
  "version": "${project.version}",
  "private": true,
  "scripts": {
    "build": "tsc",
    "test": "npm run build && node --test \"dist/**/*.test.js\"",
    "start": "node dist/main.js"
  },
  "devDependencies": {
    "@types/node": "22.15.3",
    "typescript": "5.8.3"
  }
}
