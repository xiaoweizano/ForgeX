<!doctype html>
<html lang="en">
  <head>
    <meta charset="utf-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1" />
    <title>${project.name}</title>
    <style>
      body {
        font-family: system-ui, sans-serif;
        margin: 0;
        padding: 2rem;
        background: #f7f7f5;
        color: #1f2328;
      }
      main {
        max-width: 36rem;
        margin: 0 auto;
      }
      form {
        display: flex;
        gap: 0.5rem;
        margin-bottom: 1rem;
      }
      input[type='text'] {
        flex: 1;
        padding: 0.4rem 0.6rem;
      }
      ul {
        list-style: none;
        padding: 0;
      }
      li {
        padding: 0.35rem 0;
      }
    </style>
  </head>
  <body>
    <main id="app"></main>
    <script type="module" src="./dist/main.js"></script>
  </body>
</html>
