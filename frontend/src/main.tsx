import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { BrowserRouter } from "react-router-dom";
import App from "./App";
import { AuthProvider } from "./auth/AuthContext";
import "./index.css";

/*
  The entry point. Read it from the inside out:
    <App />            - the route table
    <AuthProvider>     - makes "who is logged in" available to every component
    <BrowserRouter>    - enables URL based navigation
    <StrictMode>       - dev-only helper: renders twice to reveal bugs (you will see effects run twice in dev)
*/
createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <BrowserRouter>
      <AuthProvider>
        <App />
      </AuthProvider>
    </BrowserRouter>
  </StrictMode>,
);
