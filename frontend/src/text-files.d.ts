/** HTML files imported as text with the import attribute `loader: 'text'` (specs only). */
declare module '*.html' {
  const content: string;
  export default content;
}
