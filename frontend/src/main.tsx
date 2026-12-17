import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { BrowserRouter } from "react-router-dom";
import { QueryClientProvider } from "@tanstack/react-query";
import { createQueryClient } from "./api/queries";
import App from "./App";
import { AuthProvider } from "./auth/AuthContext";
import "./index.css";

/*
  The entry point. Read it from the inside out:
    <App />            - the route table
    <AuthProvider>     - makes "who is logged in" available to every component
    <BrowserRouter>    - enables URL based navigation
    <QueryClientProvider> - the React Query cache for all server data (api/queries.ts)
    <StrictMode>       - dev-only helper: renders twice to reveal bugs (you will see effects run twice in dev)
*/
const queryClient = createQueryClient();

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <AuthProvider>
          <App />
        </AuthProvider>
      </BrowserRouter>
    </QueryClientProvider>
  </StrictMode>,
);
