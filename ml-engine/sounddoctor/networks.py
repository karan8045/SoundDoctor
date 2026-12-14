import torch
from torch import nn


def classifier(mobile=False):
    blocks = [nn.Conv2d(1, 12, 3, padding=1), nn.BatchNorm2d(12), nn.ReLU(), nn.MaxPool2d(2)]
    for channels in (12, 24):
        if mobile:
            blocks.extend([nn.Conv2d(channels, channels, 3, padding=1, groups=channels),
                           nn.ReLU(), nn.Conv2d(channels, channels * 2, 1)])
        else:
            blocks.append(nn.Conv2d(channels, channels * 2, 3, padding=1))
        blocks.extend([nn.BatchNorm2d(channels * 2), nn.ReLU(), nn.MaxPool2d(2)])
    return nn.Sequential(*blocks, nn.AdaptiveAvgPool2d(1), nn.Flatten(), nn.Linear(48, 1))


def autoencoder():
    return nn.Sequential(nn.Conv2d(1, 8, 4, 2, 1), nn.ReLU(),
                         nn.Conv2d(8, 4, 4, 2, 1), nn.ReLU(),
                         nn.ConvTranspose2d(4, 8, 4, 2, 1), nn.ReLU(),
                         nn.ConvTranspose2d(8, 1, 4, 2, 1))


class Scorer(nn.Module):
    def __init__(self, net, mean, scale, reconstruction):
        super().__init__()
        self.net, self.reconstruction = net, reconstruction
        self.register_buffer("mean", torch.tensor(float(mean)))
        self.register_buffer("scale", torch.tensor(float(scale)))

    def forward(self, mel):
        x = (mel - self.mean) / self.scale
        out = self.net(x)
        return (out - x).square().mean((1, 2, 3)) if self.reconstruction else out.flatten()


def fit(name, x, y, device, epochs):
    torch.manual_seed(72)
    reconstruction = name == "autoencoder"
    net = autoencoder() if reconstruction else classifier(name == "mobile")
    if reconstruction:
        x, y = x[y == 0], y[y == 0]
    model = Scorer(net, x.mean(), max(x.std(), 1e-6), reconstruction).to(device)
    optimizer = torch.optim.Adam(net.parameters(), lr=.003)
    criterion = nn.BCEWithLogitsLoss(pos_weight=torch.tensor(float((y == 0).sum() / max(y.sum(), 1)), device=device))
    batches = torch.utils.data.DataLoader(torch.utils.data.TensorDataset(
        torch.from_numpy(x), torch.from_numpy(y).float()), batch_size=16, shuffle=True)
    for _ in range(epochs):
        for batch, target in batches:
            optimizer.zero_grad()
            score = model(batch.to(device))
            loss = score.mean() if reconstruction else criterion(score, target.to(device))
            loss.backward()
            optimizer.step()
    return model.cpu().eval()
