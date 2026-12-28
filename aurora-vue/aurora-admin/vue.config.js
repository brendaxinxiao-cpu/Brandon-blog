const { defineConfig } = require('@vue/cli-service')
const path = require('path')
function resolve(dir) {
  return path.join(__dirname, dir)
}
const apiTarget = process.env.VUE_APP_API_PROXY_TARGET || 'http://localhost:8080'
module.exports = defineConfig({
  publicPath: process.env.NODE_ENV === 'production' ? (process.env.AURORA_ADMIN_AT_ROOT === '1' ? '/' : '/admin/') : '/',
  transpileDependencies: true,
  productionSourceMap: false,
  devServer: {
    proxy: {
      '/api': {
        target: apiTarget,
        changeOrigin: true,
        pathRewrite: {
          '^/api': ''
        }
      }
    }
  },
  chainWebpack: (config) => {
    config.resolve.alias.set('@', resolve('src'))
  }
})
