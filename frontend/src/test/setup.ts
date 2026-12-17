// Runs before every test file: adds DOM matchers like toBeInTheDocument() / toBeDisabled(),
// and unmounts rendered components after each test.
import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterEach } from "vitest";

afterEach(() => cleanup());
