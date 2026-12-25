const basePrice = 39;
const sstRate = 0.08;
const processingFee = 1;
const sst = basePrice * sstRate;

export const bmEbookPrice = {
  price: `RM ${basePrice}`,
  original: 'RM 79',
  total: `RM ${(basePrice + sst + processingFee).toFixed(2)}`,
  surcharge: `SST 8% (RM ${sst.toFixed(2)}) + RM ${processingFee.toFixed(2)}`,
};
