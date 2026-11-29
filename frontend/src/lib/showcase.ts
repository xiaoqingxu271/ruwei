export type ShowcaseCase = {
  id: string
  title: string
  category: string
  image: string
  original?: string
  prompt: string
  description: string
}

export const SHOWCASE_CASES: ShowcaseCase[] = [
  {
    id: 'watch',
    title: '山野运动腕表',
    category: '场景氛围图',
    image: '/showcase/watch.webp',
    original: '/showcase/watch-original.webp',
    prompt: '把这块运动手表放到清晨的山野岩石上，保留黑色表身与表带细节，远处有云海，使用自然侧逆光，输出高级运动品牌广告感画面。',
    description: '从普通白底图，扩展到具有环境叙事的品牌场景。',
  },
  {
    id: 'perfume',
    title: '晨光花香香水',
    category: '商业摄影',
    image: '/showcase/perfume.webp',
    original: '/showcase/perfume-original.webp',
    prompt: '保留香水瓶与金色瓶盖，将背景替换为晨光中的山野花园，瓶身通透，周围有少量白色小花和自然岩石，画面温暖、真实、适合电商详情页。',
    description: '保留瓶身材质，用自然光建立产品气质。',
  },
  {
    id: 'sneaker',
    title: '城市晨跑鞋',
    category: '商品主图',
    image: '/showcase/sneaker.webp',
    original: '/showcase/sneaker-original.webp',
    prompt: '把这双米白色跑鞋放到清晨湿润的城市跑道上，低机位拍摄，侧逆晨光，背景轻微虚化，鞋体完整清晰，突出鞋底与织物细节。',
    description: '用低机位与湿地反光强化运动产品的速度感。',
  },
  {
    id: 'skincare',
    title: '清透水感护肤',
    category: '氛围精修',
    image: '/showcase/skincare.webp',
    prompt: '为磨砂玻璃精华瓶生成清透的水感场景，浅灰绿色石材，细腻水波与植物叶影，自然光，保留瓶体轮廓与玻璃材质。',
    description: '用水波、石材和叶影建立清透的产品感受。',
  },
  {
    id: 'headphones',
    title: '暗场声学耳机',
    category: '光影重塑',
    image: '/showcase/headphones.webp',
    prompt: '为黑色头戴式耳机生成暗色摄影棚广告图，拉丝金属展台，温暖侧光勾勒耳罩边缘，轻微烟雾层次，突出皮革和金属质感。',
    description: '通过轮廓光与金属展台强化材质和力量感。',
  },
  {
    id: 'coffee',
    title: '午后精品咖啡',
    category: '生活方式图',
    image: '/showcase/coffee.webp',
    prompt: '把深绿色咖啡包装放进现代咖啡空间，搭配陶瓷杯与少量咖啡豆，温暖午后窗光，背景自然虚化，突出包装纸张质感。',
    description: '把包装放进真实使用场景，补足生活方式表达。',
  },
]
