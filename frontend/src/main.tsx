import React from 'react';
import ReactDOM from 'react-dom/client';
import { App } from './App';
import './styles.css';
// highlight.js 的 GitHub Light 配色。属于已装依赖自带的静态资源，不算新增依赖（#63 要求新增依赖 ≤ 2 个）。
import 'highlight.js/styles/github.css';

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
);
