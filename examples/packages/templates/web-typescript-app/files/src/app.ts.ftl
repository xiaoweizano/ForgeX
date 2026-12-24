export interface TodoItem {
  id: number;
  title: string;
  done: boolean;
}

export interface AppState {
  title: string;
  items: TodoItem[];
}

export function createState(title: string): AppState {
  return { title, items: [] };
}

export function addItem(state: AppState, title: string): AppState {
  const trimmed = title.trim();
  if (trimmed.length === 0) {
    return state;
  }
  const nextId = state.items.reduce((max, item) => Math.max(max, item.id), 0) + 1;
  return {
    ...state,
    items: [...state.items, { id: nextId, title: trimmed, done: false }],
  };
}

export function toggleItem(state: AppState, id: number): AppState {
  return {
    ...state,
    items: state.items.map((item) => (item.id === id ? { ...item, done: !item.done } : item)),
  };
}

export function remaining(state: AppState): number {
  return state.items.filter((item) => !item.done).length;
}
