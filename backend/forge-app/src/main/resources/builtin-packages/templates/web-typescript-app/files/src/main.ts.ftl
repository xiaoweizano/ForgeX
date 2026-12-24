import { addItem, createState, remaining, toggleItem, type AppState } from './app.js';

let state: AppState = createState('ForgeX Tasks');

function render(): void {
  const root = document.getElementById('app');
  if (root === null) {
    return;
  }
  root.textContent = '';

  const heading = document.createElement('h1');
  heading.textContent = state.title + ' — ' + remaining(state) + ' remaining';
  root.appendChild(heading);

  const form = document.createElement('form');
  const input = document.createElement('input');
  input.type = 'text';
  input.placeholder = 'Add a task';
  input.setAttribute('aria-label', 'New task');
  const button = document.createElement('button');
  button.type = 'submit';
  button.textContent = 'Add';
  form.append(input, button);
  form.addEventListener('submit', (event) => {
    event.preventDefault();
    state = addItem(state, input.value);
    input.value = '';
    render();
  });
  root.appendChild(form);

  const list = document.createElement('ul');
  for (const item of state.items) {
    const entry = document.createElement('li');
    const label = document.createElement('label');
    const checkbox = document.createElement('input');
    checkbox.type = 'checkbox';
    checkbox.checked = item.done;
    checkbox.addEventListener('change', () => {
      state = toggleItem(state, item.id);
      render();
    });
    label.append(checkbox, document.createTextNode(' ' + item.title));
    entry.appendChild(label);
    list.appendChild(entry);
  }
  root.appendChild(list);
}

render();
