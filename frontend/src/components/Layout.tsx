import { Outlet } from "react-router-dom";
import { Navbar } from "./Navbar";

/** The frame around every page: navbar on top, page content in the middle (<Outlet />), footer below. */
export function Layout() {
  return (
    <div className="flex min-h-screen flex-col">
      <Navbar />
      <main className="mx-auto w-full max-w-6xl flex-1 px-4 py-8">
        <Outlet />
      </main>
      <footer className="border-t border-slate-200 py-4 text-center text-xs text-slate-500">
        CineReserve - learning project
      </footer>
    </div>
  );
}
