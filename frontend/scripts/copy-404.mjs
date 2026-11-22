// GitHub Pages non conosce le rotte di React Router: un indirizzo come /<repo>/negozi
// riceverebbe un 404. Copiando index.html in 404.html, Pages serve l'app anche su quegli
// indirizzi e React Router mostra la pagina giusta.
import { copyFile } from 'node:fs/promises'

await copyFile(new URL('../dist/index.html', import.meta.url), new URL('../dist/404.html', import.meta.url))
console.log('dist/404.html creato')
