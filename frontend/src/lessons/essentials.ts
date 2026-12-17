/*
  LESSON 1 - JavaScript / TypeScript essentials, runnable.

  Run it from the frontend folder:      npm run lesson
  Then change the code and run again. Experiment! Every block prints what it computes.
  Nothing here is used by the app; it only exists to learn from.
*/

interface Movie {
  id: number;
  title: string;
  genre: string;
  rating: number;
  durationMinutes: number;
}

const movies: Movie[] = [
  { id: 1, title: "Midnight on Platform 9", genre: "Thriller", rating: 8.1, durationMinutes: 128 },
  { id: 2, title: "The Last Monsoon", genre: "Drama", rating: 7.8, durationMinutes: 142 },
  { id: 3, title: "Orbit Heist", genre: "Sci-Fi", rating: 8.4, durationMinutes: 135 },
  { id: 4, title: "Chai & Chaos", genre: "Comedy", rating: 7.2, durationMinutes: 118 },
  { id: 5, title: "Echoes of Hampi", genre: "Adventure", rating: 8.0, durationMinutes: 149 },
];

const section = (title: string) => console.log(`\n=== ${title} ===`);

// ---------------------------------------------------------------- 1. ARROW FUNCTIONS
section("1. Arrow functions");

// classic function
function addOld(a: number, b: number): number {
  return a + b;
}
// arrow function: same thing, shorter. With ONE expression the `return` and braces can be dropped.
const add = (a: number, b: number): number => a + b;
const double = (n: number) => n * 2; // a single parameter still gets (parentheses) in TypeScript style
console.log(addOld(2, 3), add(2, 3), double(21));

// Arrow functions are everywhere in React: onClick={() => setCount(count + 1)}
const greet = (name: string) => `Hello, ${name}!`; // `template string` with ${value} inside
console.log(greet("Reema"));

// ---------------------------------------------------------------- 2. DESTRUCTURING
section("2. Destructuring");

const movie = movies[0];

// Without destructuring:
const t1 = movie.title;
const r1 = movie.rating;
// With destructuring: pull several fields out in one line.
const { title, rating, genre: category = "Unknown" } = movie; // rename genre -> category, with a default
console.log(t1, r1, "|", title, rating, category);

// Arrays destructure by POSITION:
const [first, second, ...others] = movies;
console.log(first.title, "|", second.title, "|", others.length, "more");

// In function parameters (this is how React components receive props):
const describe = ({ title, durationMinutes }: Movie) => `${title} (${durationMinutes} min)`;
console.log(describe(movie));

// Spread (...) copies objects/arrays. React state is NEVER changed in place, always copied:
const updated = { ...movie, rating: 9.9 }; // new object, same fields, new rating
const withNewMovie = [...movies, { ...movie, id: 99 }]; // new array with one more item
console.log(movie.rating, updated.rating, movies.length, withNewMovie.length);

// ---------------------------------------------------------------- 3. ARRAY METHODS
section("3. map, filter, reduce");

// map: transform every item -> a NEW array of the same length. (React: turn data into JSX list items)
const titles = movies.map((m) => m.title);
console.log("map   :", titles);

// filter: keep only the items where the function returns true -> a NEW, shorter array
const goodMovies = movies.filter((m) => m.rating >= 8);
console.log("filter:", goodMovies.map((m) => m.title));

// reduce: boil a whole array down to ONE value. Arguments: (running total, current item) and a start value.
const totalMinutes = movies.reduce((sum, m) => sum + m.durationMinutes, 0);
console.log("reduce (total minutes):", totalMinutes, "| average:", (totalMinutes / movies.length).toFixed(1));

// reduce can build objects too - this is exactly how groupBy() in src/lib/format.ts works:
const byGenreCount = movies.reduce<Record<string, number>>((counts, m) => {
  counts[m.genre] = (counts[m.genre] ?? 0) + 1;
  return counts;
}, {});
console.log("reduce (object):", byGenreCount);

// Chaining: each method returns an array, so you can call the next one directly.
const topTitlesShort = movies
  .filter((m) => m.rating >= 8)
  .sort((a, b) => b.rating - a.rating) // sort by rating, best first (sort changes the array it is called on!)
  .map((m) => `${m.title} (${m.rating})`);
console.log("chain :", topTitlesShort);

// find / some / every:
console.log("find  :", movies.find((m) => m.genre === "Comedy")?.title); // `?.` = "only if it exists"
console.log("some  :", movies.some((m) => m.rating > 8.3), "| every:", movies.every((m) => m.rating > 8.3));

// ---------------------------------------------------------------- 4. PROMISES
section("4. Promises and async / await");

// A Promise is "a value that will arrive later" (a network answer, a timer ...).
// It ends in exactly one of two ways: resolved (success) or rejected (failure).
const fakeFetchMovie = (id: number): Promise<Movie> =>
  new Promise((resolve, reject) => {
    setTimeout(() => {
      const found = movies.find((m) => m.id === id);
      if (found) resolve(found);
      else reject(new Error(`Movie ${id} not found`));
    }, 200); // pretend the network takes 200 ms
  });

// 4a. With .then / .catch (what useApi.ts uses):
const withThen = () =>
  fakeFetchMovie(1)
    .then((m) => console.log("then :", m.title))
    .catch((e: Error) => console.log("catch:", e.message));

// 4b. With async/await: the same logic, but it reads top to bottom like normal code.
//     `await` pauses THIS function (not the whole program) until the promise settles.
//     Errors become ordinary try/catch.
async function withAwait() {
  try {
    const m = await fakeFetchMovie(2);
    console.log("await:", m.title);
    await fakeFetchMovie(404); // this one rejects -> jumps to catch
  } catch (e) {
    console.log("await caught:", (e as Error).message);
  } finally {
    console.log("await finally: runs either way (we use it to turn the spinner off)");
  }
}

// 4c. Run requests IN PARALLEL with Promise.all (3 requests take ~200 ms, not ~600 ms):
async function inParallel() {
  const started = Date.now();
  const [a, b, c] = await Promise.all([fakeFetchMovie(1), fakeFetchMovie(3), fakeFetchMovie(5)]);
  console.log("all   :", [a, b, c].map((m) => m.title), `in ~${Date.now() - started} ms`);
}

// Run the three demos one after another (await in a top-level async function):
async function main() {
  await withThen();
  await withAwait();
  await inParallel();
  section("Done - now open src/lib/format.ts and src/hooks/useApi.ts and find these ideas in real code");
}

main();
